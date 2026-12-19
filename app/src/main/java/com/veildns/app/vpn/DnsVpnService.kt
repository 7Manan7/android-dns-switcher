package com.veildns.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.system.OsConstants
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.veildns.app.MainActivity
import com.veildns.app.R
import com.veildns.app.data.local.QueryLogDao
import com.veildns.app.data.model.ConnectionState
import com.veildns.app.data.model.DnsProvider
import com.veildns.app.data.model.ProtocolMode
import com.veildns.app.data.model.QueryLogEntry
import com.veildns.app.data.prefs.UserPreferencesRepository
import com.veildns.app.data.repository.ProviderRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class DnsVpnService : VpnService() {

    @Inject lateinit var stateHolder: VpnStateHolder
    @Inject lateinit var prefsRepository: UserPreferencesRepository
    @Inject lateinit var providerRepository: ProviderRepository
    @Inject lateinit var bootstrapDns: BootstrapDns
    @Inject lateinit var queryLogDao: QueryLogDao

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var tunInterface: ParcelFileDescriptor? = null
    private var dohResolver: DohResolver? = null
    private var packetLoop: TunPacketLoop? = null
    private var loopJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var activeProvider: DnsProvider? = null
    private var activeMode: ProtocolMode = ProtocolMode.DOH
    private var captivePortalPaused = false
    private var logCounter = 0

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        checkPrivateDnsConflict()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                stopVpnAndService()
                return START_NOT_STICKY
            }

            ACTION_CONNECT, ACTION_RECONFIGURE, null -> {
                // Satisfy Android 14+ foreground service requirement immediately
                startForegroundWithNotification(
                    title = "VeilDNS",
                    text = "Connecting…",
                )
                serviceScope.launch {
                    establishOrReconfigure()
                }
            }
        }
        return START_STICKY
    }

    private suspend fun establishOrReconfigure() {
        checkPrivateDnsConflict()
        val prefs = prefsRepository.snapshot()
        val provider = providerRepository.getById(prefs.selectedProviderId)
        val mode = prefs.protocolMode

        activeProvider = provider
        activeMode = mode
        captivePortalPaused = false

        stateHolder.setConnectionState(ConnectionState.Connecting(provider, mode))
        updateNotification(
            title = "VeilDNS • Connecting",
            text = "${provider.name} (${mode.shortLabel})",
        )

        // Pre-populate bootstrap map for custom or built-in DoH host before bringing TUN up
        bootstrapDns.registerProvider(provider)
        if (mode == ProtocolMode.DOH) {
            val host = BootstrapDns.extractHost(provider.dohUrl)
            if (host != null && !bootstrapDns.hasBootstrapForHost(host)) {
                bootstrapDns.preResolveHost(host)
            }
        }

        // Tear down any previous TUN / packet loop before establishing new one
        tearDownTunnelOnly()

        try {
            val builder = Builder()
                .setSession("VeilDNS - ${provider.name}")
                .setMtu(1500)
                .allowFamily(OsConstants.AF_INET)
                .allowFamily(OsConstants.AF_INET6)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }

            // Virtual TUN addresses for both IPv4 & IPv6
            builder.addAddress(TUN_IPV4, 32)
            builder.addAddress(TUN_IPV6, 128)

            // Always disallow our own package to prevent routing loops
            runCatching { builder.addDisallowedApplication(packageName) }
            // Apply user-configured App Bypass exclusions
            prefs.bypassedPackages.forEach { pkg ->
                if (pkg != packageName) {
                    runCatching { builder.addDisallowedApplication(pkg) }
                }
            }

            val ipStackLabel: String
            if (mode == ProtocolMode.DOH) {
                // Mode A: Local DNS-only DoH Tunnel — route ONLY dummy DNS server IPs
                builder.addDnsServer(DUMMY_DNS_IPV4)
                builder.addDnsServer(DUMMY_DNS_IPV6)
                builder.addRoute(DUMMY_DNS_IPV4, 32)
                builder.addRoute(DUMMY_DNS_IPV6, 128)
                ipStackLabel = if (provider.hasIpv6) "IPv4/IPv6" else "IPv4"
            } else {
                // Mode B: Plain UDP/IP DNS fallback — direct DNS server IPs, no routes
                provider.ipv4.forEach { ip -> builder.addDnsServer(ip) }
                provider.ipv6.forEach { ip -> builder.addDnsServer(ip) }
                ipStackLabel = if (provider.hasIpv6) "Dual-Stack" else "IPv4"
            }

            val pfd = builder.establish()
                ?: throw IllegalStateException("VPN interface could not be established")
            tunInterface = pfd

            if (mode == ProtocolMode.DOH) {
                val resolver = DohResolver(this, bootstrapDns)
                dohResolver = resolver
                val logEnabled = prefs.queryLogEnabled
                val loop = TunPacketLoop(
                    tunInterface = pfd,
                    dohResolver = resolver,
                    dohUrl = provider.dohUrl,
                    onQueryLogged = { domain, qType, latencyMs, status ->
                        if (logEnabled) {
                            serviceScope.launch {
                                queryLogDao.insert(
                                    QueryLogEntry(
                                        domain = domain,
                                        queryType = qType,
                                        providerName = provider.name,
                                        latencyMs = latencyMs,
                                        timestampMs = System.currentTimeMillis(),
                                        status = status,
                                    )
                                )
                                logCounter++
                                if (logCounter % 100 == 0) {
                                    queryLogDao.trimTo(500)
                                }
                            }
                        }
                    },
                )
                packetLoop = loop
                loopJob = serviceScope.launch(Dispatchers.IO) {
                    loop.run(serviceScope)
                }
            }

            registerNetworkCallback(prefs.autoPauseOnCaptivePortal)

            val connectedState = ConnectionState.Connected(
                provider = provider,
                protocolMode = mode,
                connectedAtEpochMs = System.currentTimeMillis(),
                ipStackLabel = ipStackLabel,
            )
            stateHolder.setConnectionState(connectedState)
            updateNotification(
                title = "Protected • ${mode.shortLabel}",
                text = provider.name,
            )
            VpnTileService.requestTileUpdate(this)
        } catch (t: Throwable) {
            tearDownTunnelOnly()
            stateHolder.setConnectionState(
                ConnectionState.Error(
                    message = t.message ?: "Failed to start VeilDNS",
                    provider = provider,
                )
            )
            VpnTileService.requestTileUpdate(this)
            stopSelf()
        }
    }

    private fun registerNetworkCallback(autoPauseCaptivePortal: Boolean) {
        unregisterNetworkCallback()
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                checkPrivateDnsConflict()
                if (!autoPauseCaptivePortal) return
                val isCaptivePortal =
                    networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
                if (isCaptivePortal && !captivePortalPaused) {
                    captivePortalPaused = true
                    tearDownTunnelOnly()
                    updateNotification(
                        title = "VeilDNS • Paused",
                        text = "Captive portal detected — tap to reconnect after sign-in",
                    )
                    stateHolder.setConnectionState(ConnectionState.Disconnected)
                    VpnTileService.requestTileUpdate(this@DnsVpnService)
                }
            }

            override fun onAvailable(network: Network) {
                checkPrivateDnsConflict()
            }
        }
        runCatching {
            cm.registerNetworkCallback(request, callback)
            networkCallback = callback
        }
    }

    private fun unregisterNetworkCallback() {
        val cb = networkCallback ?: return
        networkCallback = null
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
    }

    private fun checkPrivateDnsConflict() {
        val privateDnsMode = runCatching {
            Settings.Global.getString(contentResolver, "private_dns_mode")
        }.getOrNull()
        stateHolder.setPrivateDnsConflict(privateDnsMode == "hostname")
    }

    private fun tearDownTunnelOnly() {
        packetLoop?.stop()
        packetLoop = null
        loopJob?.cancel()
        loopJob = null
        dohResolver?.shutdown()
        dohResolver = null
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    private fun stopVpnAndService() {
        unregisterNetworkCallback()
        tearDownTunnelOnly()
        stateHolder.setConnectionState(ConnectionState.Disconnected)
        VpnTileService.requestTileUpdate(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        stopVpnAndService()
        super.onRevoke()
    }

    override fun onDestroy() {
        unregisterNetworkCallback()
        tearDownTunnelOnly()
        serviceScope.cancel()
        if (stateHolder.connectionState.value !is ConnectionState.Error) {
            stateHolder.setConnectionState(ConnectionState.Disconnected)
        }
        VpnTileService.requestTileUpdate(this)
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.vpn_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.vpn_notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(title: String, text: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DnsVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_shield)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                0,
                getString(R.string.action_disconnect),
                disconnectIntent,
            )
            .build()
    }

    private fun startForegroundWithNotification(title: String, text: String) {
        val notification = buildNotification(title, text)
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    }

    private fun updateNotification(title: String, text: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(title, text))
    }

    companion object {
        const val ACTION_CONNECT = "com.veildns.app.action.CONNECT"
        const val ACTION_DISCONNECT = "com.veildns.app.action.DISCONNECT"
        const val ACTION_RECONFIGURE = "com.veildns.app.action.RECONFIGURE"

        private const val CHANNEL_ID = "veildns_vpn_status"
        private const val NOTIFICATION_ID = 1001

        private const val TUN_IPV4 = "10.111.222.1"
        private const val TUN_IPV6 = "fd00:1:fd00:1::1"
        private const val DUMMY_DNS_IPV4 = "10.111.222.2"
        private const val DUMMY_DNS_IPV6 = "fd00:1:fd00:1::2"

        fun start(context: Context) {
            val intent = Intent(context, DnsVpnService::class.java).apply {
                action = ACTION_CONNECT
            }
            context.startForegroundService(intent)
        }

        fun reconfigure(context: Context) {
            val intent = Intent(context, DnsVpnService::class.java).apply {
                action = ACTION_RECONFIGURE
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, DnsVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            }
            context.startService(intent)
        }
    }
}
