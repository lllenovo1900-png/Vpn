package com.v2ray.ang.handler

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import java.net.URI
import java.net.URLDecoder

/**
 * Local-only conversion of compatible standalone nodes. This is not a Clash or
 * sing-box runtime: routing rules, chains and unknown security options are not translated.
 */
internal object ShieldImport {
    data class Converted(val profiles: List<ProfileItem>, val rejected: Int)

    fun normalize(input: String): String {
        val text = input.trim().trimStart('\uFEFF').trim()
        val uri = runCatching { URI(text) }.getOrNull() ?: return text
        val allowed = when (uri.scheme?.lowercase()) {
            "clash", "clashmeta", "mihomo", "flclash" -> uri.host == "install-config"
            "sing-box" -> uri.host == "import-remote-profile"
            "v2rayng" -> uri.host == "install-config"
            else -> false
        }
        if (!allowed) return text
        val url = uri.rawQuery?.split('&')?.firstNotNullOfOrNull {
            val pair = it.split('=', limit = 2)
            if (pair.size == 2 && pair[0] == "url")
                runCatching { URLDecoder.decode(pair[1], "UTF-8") }.getOrNull()
            else null
        } ?: return text
        val target = runCatching { URI(url) }.getOrNull() ?: return text
        return if (target.scheme.equals("https", true) && !target.host.isNullOrBlank() &&
            !url.any { it == '\n' || it == '\r' }) url else text
    }

    private fun Map<*, *>.str(key: String): String? = when (val v = this[key]) {
        is String -> v
        is Number -> v.toString()
        else -> null
    }
    private fun Map<*, *>.obj(key: String): Map<*, *>? = this[key] as? Map<*, *>
    private fun Map<*, *>.only(vararg keys: String) = this.keys.all { it in keys }
    private fun Map<*, *>.flag(key: String, default: Boolean = false): Boolean {
        require(!containsKey(key) || this[key] is Boolean)
        return this[key] as? Boolean ?: default
    }
    private fun Map<*, *>.csv(key: String): String? = when (val v = this[key]) {
        null -> null
        is List<*> -> { require(v.all { it is String }); v.joinToString(",") }
        is String -> v
        else -> error("Invalid list")
    }

    fun convert(input: String?): Converted? {
        val text = input?.trim()?.trimStart('\uFEFF') ?: return null
        if (!text.contains("proxies") && !text.contains("outbounds")) return null
        if (text.length > 4_000_000) return null
        val root = runCatching {
            val options = LoaderOptions().apply {
                setAllowDuplicateKeys(false)
                setAllowRecursiveKeys(false)
                setMaxAliasesForCollections(25)
                setNestingDepthLimit(40)
                setCodePointLimit(4_000_000)
            }
            Yaml(SafeConstructor(options)).load<Any>(text) as? Map<*, *>
        }.getOrNull() ?: return null
        val isClash = root["proxies"] is List<*>
        val entries = if (isClash) root["proxies"] as List<*> else {
            // Xray's native JSON uses "protocol", not sing-box's "type".
            val list = root["outbounds"] as? List<*> ?: return null
            if (list.none { (it as? Map<*, *>)?.containsKey("type") == true }) return null
            list
        }
        if (entries.size > 2000) return Converted(emptyList(), 1)
        val profiles = mutableListOf<ProfileItem>()
        var rejected = 0
        for (entry in entries) {
            val node = entry as? Map<*, *>
            if (node == null) { rejected++; continue }
            val type = node.str("type")?.lowercase()
            if (!isClash && type in setOf("direct", "block", "dns", "selector", "urltest")) continue
            val profile = runCatching { if (isClash) clash(node) else sing(node) }.getOrNull()
            if (profile == null) rejected++ else profiles += profile
        }
        return Converted(profiles, rejected)
    }

    private fun base(node: Map<*, *>, type: String?, clash: Boolean): ProfileItem {
        val kind = when (type) {
            "vless" -> EConfigType.VLESS
            "vmess" -> EConfigType.VMESS
            "trojan" -> EConfigType.TROJAN
            "ss", "shadowsocks" -> EConfigType.SHADOWSOCKS
            "hysteria2" -> EConfigType.HYSTERIA2
            "socks5", "socks" -> EConfigType.SOCKS
            else -> error("Unsupported protocol")
        }
        val server = node.str("server")?.takeIf { it.isNotBlank() } ?: error("No server")
        val port = node.str(if (clash) "port" else "server_port")?.toIntOrNull() ?: error("No port")
        require(port in 1..65535)
        val p = ProfileItem.create(kind)
        p.server = server.removeSurrounding("[", "]")
        p.serverPort = port.toString()
        p.remarks = node.str(if (clash) "name" else "tag")?.takeIf { it.isNotBlank() } ?: "Imported node"
        p.network = "tcp"
        p.headerType = "none"
        p.security = "none"
        p.insecure = false
        if (kind == EConfigType.SOCKS) {
            p.username = node.str("username")
            p.password = node.str("password")
        } else {
            val auth = if (kind == EConfigType.VLESS || kind == EConfigType.VMESS) "uuid" else "password"
            p.password = node.str(auth)?.takeIf { it.isNotBlank() } ?: error("No authentication")
        }
        return p
    }

    private fun clash(n: Map<*, *>): ProfileItem {
        val p = base(n, n.str("type")?.lowercase(), true)
        val common = arrayOf("type","name","server","port","udp","password","uuid","cipher","alterId",
            "flow","tls","servername","sni","skip-cert-verify","alpn","client-fingerprint","network",
            "ws-opts","grpc-opts","reality-opts","username","obfs","obfs-password","up","down")
        require(n.only(*common))
        require(!n.containsKey("flow") || p.configType == EConfigType.VLESS)
        require(!n.containsKey("alterId") || p.configType == EConfigType.VMESS)
        require(!n.containsKey("cipher") || p.configType in setOf(EConfigType.VMESS, EConfigType.SHADOWSOCKS))
        require(n.keys.none { it in setOf("obfs","obfs-password","up","down") } || p.configType == EConfigType.HYSTERIA2)
        require(!n.containsKey("ws-opts") || n.obj("ws-opts") != null)
        require(!n.containsKey("grpc-opts") || n.obj("grpc-opts") != null)
        when (p.configType) {
            EConfigType.VLESS -> { p.method = "none"; p.flow = n.str("flow") }
            EConfigType.VMESS -> { require((n.str("alterId") ?: "0") == "0"); p.method = n.str("cipher") ?: "auto" }
            EConfigType.SHADOWSOCKS -> {
                require(n.only("type","name","server","port","udp","password","cipher"))
                p.method = n.str("cipher") ?: error("Missing cipher")
            }
            EConfigType.SOCKS -> require(n.only("type","name","server","port","udp","username","password"))
            else -> {}
        }
        val tls = n.flag("tls", p.configType == EConfigType.TROJAN || p.configType == EConfigType.HYSTERIA2)
        if (p.configType == EConfigType.TROJAN || p.configType == EConfigType.HYSTERIA2) require(tls)
        p.security = if (tls) "tls" else "none"
        p.sni = n.str("servername") ?: n.str("sni")
        p.insecure = n.flag("skip-cert-verify")
        p.alpn = n.csv("alpn")
        p.fingerPrint = n.str("client-fingerprint")
        n.obj("reality-opts")?.let {
            require(p.configType == EConfigType.VLESS && tls && it.only("public-key","short-id"))
            p.security = "reality"
            p.publicKey = it.str("public-key")?.takeIf { v -> v.isNotBlank() } ?: error("Missing key")
            p.shortId = it.str("short-id")
        }
        require(!n.containsKey("reality-opts") || p.security == "reality")
        transport(p, n.str("network") ?: "tcp", n.obj("ws-opts"), n.obj("grpc-opts"), true)
        if (p.configType == EConfigType.HYSTERIA2) {
            require(tls && p.network == "tcp")
            p.network = "hysteria"
            p.obfs = n.str("obfs")
            require(p.obfs == null || p.obfs == "salamander")
            p.obfsPassword = n.str("obfs-password")
            require(p.obfs == null || !p.obfsPassword.isNullOrBlank())
            p.bandwidthUp = n.str("up")
            p.bandwidthDown = n.str("down")
        }
        return p
    }

    private fun sing(n: Map<*, *>): ProfileItem {
        val p = base(n, n.str("type")?.lowercase(), false)
        require(n.only("type","tag","server","server_port","uuid","password","method","security","alter_id",
            "flow","tls","transport","username","version","obfs","up_mbps","down_mbps"))
        require(!n.containsKey("flow") || p.configType == EConfigType.VLESS)
        require(!n.containsKey("alter_id") || p.configType == EConfigType.VMESS)
        require(!n.containsKey("security") || p.configType == EConfigType.VMESS)
        require(!n.containsKey("method") || p.configType == EConfigType.SHADOWSOCKS)
        require(n.keys.none { it in setOf("obfs","up_mbps","down_mbps") } || p.configType == EConfigType.HYSTERIA2)
        when (p.configType) {
            EConfigType.VLESS -> { p.method = "none"; p.flow = n.str("flow") }
            EConfigType.VMESS -> { require((n.str("alter_id") ?: "0") == "0"); p.method = n.str("security") ?: "auto" }
            EConfigType.SHADOWSOCKS -> {
                require(n.only("type","tag","server","server_port","method","password"))
                p.method = n.str("method") ?: error("Missing cipher")
            }
            EConfigType.SOCKS -> {
                require(n.only("type","tag","server","server_port","version","username","password"))
                require(n.str("version") == null || n.str("version") == "5")
            }
            else -> {}
        }
        n.obj("tls")?.let { t ->
            require(t.only("enabled","server_name","insecure","alpn","utls","reality"))
            if (t.flag("enabled")) {
                p.security = "tls"
                p.sni = t.str("server_name")
                p.insecure = t.flag("insecure")
                p.alpn = t.csv("alpn")
                require(!t.containsKey("utls") || t.obj("utls") != null)
                require(!t.containsKey("reality") || t.obj("reality") != null)
                t.obj("utls")?.let { u ->
                    require(u.only("enabled","fingerprint"))
                    if (u.flag("enabled")) p.fingerPrint = u.str("fingerprint") ?: error("Missing fingerprint")
                }
                t.obj("reality")?.let { r ->
                    require(r.only("enabled","public_key","short_id"))
                    if (r.flag("enabled")) {
                        require(p.configType == EConfigType.VLESS)
                        p.security = "reality"
                        p.publicKey = r.str("public_key")?.takeIf { it.isNotBlank() } ?: error("Missing key")
                        p.shortId = r.str("short_id")
                    }
                }
            } else require(t.only("enabled"))
        }
        require(!n.containsKey("tls") || n.obj("tls") != null)
        n.obj("transport")?.let { t ->
            when (val kind = t.str("type")) {
                "ws" -> { require(t.only("type","path","headers")); transport(p, kind, t, null, false) }
                "grpc" -> { require(t.only("type","service_name")); transport(p, kind, null, t, false) }
                else -> error("Unsupported transport")
            }
        }
        require(!n.containsKey("transport") || n.obj("transport") != null)
        if (p.configType == EConfigType.TROJAN || p.configType == EConfigType.HYSTERIA2) require(p.security == "tls")
        if (p.configType == EConfigType.HYSTERIA2) {
            require(p.network == "tcp")
            p.network = "hysteria"
            n.obj("obfs")?.let {
                require(it.only("type","password") && it.str("type") == "salamander")
                p.obfs = "salamander"
                p.obfsPassword = it.str("password")?.takeIf { v -> v.isNotBlank() } ?: error("Missing obfs password")
            }
            require(!n.containsKey("obfs") || p.obfs != null)
            p.bandwidthUp = n.str("up_mbps")
            p.bandwidthDown = n.str("down_mbps")
        }
        return p
    }

    private fun transport(p: ProfileItem, kind: String, ws: Map<*, *>?, grpc: Map<*, *>?, clash: Boolean) {
        require(kind in setOf("tcp","ws","grpc"))
        require(ws == null || kind == "ws")
        require(grpc == null || kind == "grpc")
        p.network = kind
        if (kind == "ws") {
            if (ws != null) {
                require(ws.only("type","path","headers"))
                p.path = ws.str("path") ?: "/"
                ws.obj("headers")?.let { headers ->
                    require(headers.keys.all { it is String && it.equals("Host", true) })
                    p.host = headers.entries.firstOrNull()?.value as? String
                    require(headers.isEmpty() || p.host != null)
                }
                require(!ws.containsKey("headers") || ws.obj("headers") != null)
            } else p.path = "/"
        }
        if (kind == "grpc") {
            require(grpc != null && grpc.only("type", if (clash) "grpc-service-name" else "service_name"))
            p.serviceName = grpc.str(if (clash) "grpc-service-name" else "service_name") ?: ""
            p.mode = "gun"
        }
    }
}
