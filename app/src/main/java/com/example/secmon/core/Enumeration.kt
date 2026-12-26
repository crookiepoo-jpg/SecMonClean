package com.example.secmon.core

/** v4.0.13 full enumeration (Cody: every scan — Bluetooth, BLE, Wi-Fi,
 *  LAN, any — full enumeration). Pure logic: every lane fills
 *  Signal.fields with ALL fields the OS exposes, nothing truncated,
 *  and digest expand / Exec `enum` / RF JSON all render the same set.
 *  Honest limits stay labelled (unrooted: no raw frames, BLE address
 *  may be randomized, LAN MAC only where ARP answered). */
object EnumLogic {
    fun fieldText(fields: List<Pair<String, String>>): String =
        fields.filter { it.second.isNotBlank() }
            .joinToString("\n") { "  ${it.first}: ${it.second}" }

    fun bandOf(freq: Int): String = when {
        freq in 2400..2500 -> "2.4GHz"
        freq in 4900..5900 -> "5GHz"
        freq in 5900..7125 -> "6GHz"
        freq in 57000..71000 -> "60GHz"
        else -> "?"
    }
    fun widthLabel(w: Int): String = when (w) {
        0 -> "20MHz"; 1 -> "40MHz"; 2 -> "80MHz"; 3 -> "160MHz"
        4 -> "80+80MHz"; 5 -> "320MHz"; else -> "width$w"
    }
    fun wifiStandardLabel(s: Int): String = when (s) {
        1 -> "802.11a/b/g (legacy)"; 4 -> "802.11n (Wi-Fi 4)"
        5 -> "802.11ac (Wi-Fi 5)"; 6 -> "802.11ax (Wi-Fi 6)"
        7 -> "802.11ad"; 8 -> "802.11be (Wi-Fi 7)"; else -> "standard$s"
    }
    /** Security/auth/cipher decoded from ScanResult.capabilities. */
    fun wifiSecurity(caps: String): String {
        val c = caps.uppercase()
        val auth = listOf("WPA3-SAE", "WPA2-PSK", "WPA-PSK", "WPA2-EAP",
            "WPA-EAP", "WPA3-EAP", "SAE", "OWE", "WEP", "WPS")
            .filter { it in c }
        val cipher = listOf("CCMP", "TKIP", "GCMP-256", "GCMP", "BIP")
            .filter { it in c }
        val ess = when { "[ESS]" in c -> "infrastructure AP"
            "[IBSS]" in c -> "ad-hoc IBSS"; else -> "" }
        return listOf(
            if (auth.isEmpty()) "OPEN (no auth)" else auth.joinToString("+"),
            cipher.joinToString("+"), ess).filter { it.isNotBlank() }
            .joinToString(" · ")
    }
    /** OUI vendor for common gear; unknown stays honest. Randomized
     *  (locally-administered) MACs are flagged, never vendor-guessed. */
    fun ouiVendor(mac: String): String {
        val hex = mac.replace(":", "").replace("-", "").uppercase()
        if (hex.length < 6) return ""
        val first = hex.substring(0, 2).toIntOrNull(16) ?: return ""
        if (first and 0x02 != 0) return "randomized/local MAC"
        return OUI[hex.substring(0, 6)] ?: "unknown OUI ${hex.substring(0, 6)}"
    }
    private val OUI = mapOf(
        "001B63" to "Apple", "3C0754" to "Apple", "F01898" to "Apple",
        "ACBC32" to "Apple", "D49A20" to "Apple", "8C8590" to "Apple",
        "001632" to "Samsung", "5C3C27" to "Samsung", "E8508B" to "Samsung",
        "8C7712" to "Samsung", "CC07AB" to "Samsung", "34AA8B" to "Samsung",
        "001A11" to "Google", "F4F5D8" to "Google", "54609B" to "Google",
        "001D0F" to "TP-Link", "50C7BF" to "TP-Link", "AC84C6" to "TP-Link",
        "001E2A" to "Netgear", "A040A0" to "Netgear", "9C3DCF" to "Netgear",
        "002272" to "Ubiquiti", "788A20" to "Ubiquiti", "F09FC2" to "Ubiquiti",
        "001CB3" to "Apple", "000C29" to "VMware", "005056" to "VMware",
        "B827EB" to "Raspberry Pi", "DCA632" to "Raspberry Pi",
        "E45F01" to "Raspberry Pi", "00155D" to "Microsoft",
        "7C1E52" to "Microsoft/Xbox", "281878" to "Microsoft",
        "001E8C" to "ASUSTek", "AC220B" to "ASUSTek", "2C56DC" to "ASUSTek",
        "001F33" to "Netgear", "0026F2" to "Netgear", "000F66" to "Cisco",
        "001B0D" to "Cisco", "F866F2" to "Intel", "8086F2" to "Intel",
        "001E64" to "Intel", "3C970E" to "Intel", "A0C589" to "Intel",
        "001A7D" to "Amazon", "FC65DE" to "Amazon", "74C246" to "Amazon",
        "44D9E7" to "Ubiquiti", "0418D6" to "Ubiquiti",
        "001132" to "Synology", "001E06" to "Wyze/iot", "7C2F80" to "iot",
        "D8A01D" to "Espressif", "240AC4" to "Espressif",
        "A4CF12" to "Espressif", "30AEA4" to "Espressif",
        "001018" to "Broadcom", "B8E856" to "Roku", "D83134" to "Roku",
        "AC3A7A" to "Roku", "001F3B" to "Intel", "001B21" to "Intel",
        "5CF370" to "TCL", "B0C559" to "TCL", "40B076" to "TCL",
        "0017F2" to "Apple", "001EC2" to "Apple", "002312" to "Apple",
        "6C709F" to "Apple", "A83F8C" to "Apple", "D4619D" to "Apple",
        "001F5B" to "Apple", "0025BC" to "Apple", "C8E0EB" to "Apple",
        "001B2F" to "Netgear", "00146C" to "Netgear", "001B2E" to "Netgear",
        "E091F5" to "Netgear", "8C3BAD" to "Netgear", "A42BB0" to "Netgear",
        "001D7E" to "Cisco-Linksys", "001839" to "Cisco-Linksys",
        "002129" to "Cisco-Linksys", "C0C1C0" to "Cisco-Linksys",
        "0018E7" to "Cisco", "001D45" to "Cisco", "00259C" to "Cisco",
        "001F9E" to "Cisco", "001E13" to "Cisco", "001F6D" to "Cisco",
        "D0577B" to "eero", "F8BBBF" to "eero", "8C8590" to "Apple",
        "00E04C" to "Realtek", "525400" to "QEMU/KVM",
        "001C42" to "Parallels", "080027" to "VirtualBox",
        "00155D" to "Microsoft Hyper-V", "001DD8" to "Microsoft",
        "28940F" to "Microsoft", "6045BD" to "Microsoft",
        "001A2B" to "Ayecom", "000DB9" to "PC Engines",
        "001E58" to "D-Link", "001195" to "D-Link", "1C7EE5" to "D-Link",
        "28107B" to "D-Link", "C8BE19" to "D-Link", "00179A" to "D-Link",
        "001CF0" to "D-Link", "001E90" to "D-Link", "0022B0" to "D-Link",
        "001D0F" to "TP-Link", "002586" to "TP-Link", "E894F6" to "TP-Link",
        "14CC20" to "TP-Link", "C025E9" to "TP-Link", "F81A67" to "TP-Link",
        "30B5C2" to "TP-Link", "60A44C" to "ASUSTek", "1C872C" to "ASUSTek",
        "50465D" to "ASUSTek", "AC9E17" to "ASUSTek", "2C4D54" to "ASUSTek",
        "001E8C" to "ASUSTek", "485B39" to "ASUSTek", "E03F49" to "ASUSTek",
        "001F33" to "Netgear", "0026F2" to "Netgear", "204E7F" to "Netgear",
        "6CB0CE" to "Netgear", "001E2A" to "Netgear", "A021B7" to "Netgear",
        "001B63" to "Apple", "001CB3" to "Apple", "002332" to "Apple",
        "002436" to "Apple", "0025BC" to "Apple", "002608" to "Apple",
        "001E52" to "Apple", "001F5B" to "Apple", "001FF3" to "Apple",
        "3C0754" to "Apple", "F01898" to "Apple", "ACBC32" to "Apple",
        "D49A20" to "Apple", "8C8590" to "Apple", "A83F8C" to "Apple",
        "001632" to "Samsung", "5C3C27" to "Samsung", "E8508B" to "Samsung",
        "8C7712" to "Samsung", "CC07AB" to "Samsung", "34AA8B" to "Samsung",
        "002454" to "Samsung", "001D25" to "Samsung", "001E7D" to "Samsung",
        "001FCC" to "Samsung", "0023D6" to "Samsung", "0024E9" to "Samsung",
        "002566" to "Samsung", "0026E2" to "Samsung", "0017C9" to "Samsung",
        "0018AF" to "Samsung", "001B98" to "Samsung", "001C43" to "Samsung",
        "001D25" to "Samsung", "001E7D" to "Samsung", "001FCC" to "Samsung",
        "001A11" to "Google", "F4F5D8" to "Google", "54609B" to "Google",
        "3C5AB4" to "Google", "94EB2C" to "Google", "A47733" to "Google",
        "001B2F" to "Netgear", "00146C" to "Netgear", "001B2E" to "Netgear",
        "B827EB" to "Raspberry Pi", "DCA632" to "Raspberry Pi",
        "E45F01" to "Raspberry Pi", "28CDC1" to "Raspberry Pi",
        "2CCF67" to "Raspberry Pi", "D83ADD" to "Raspberry Pi",
        "00155D" to "Microsoft", "7C1E52" to "Microsoft/Xbox",
        "281878" to "Microsoft", "001DD8" to "Microsoft",
        "28940F" to "Microsoft", "6045BD" to "Microsoft",
        "001A7D" to "Amazon", "FC65DE" to "Amazon", "74C246" to "Amazon",
        "40B4CD" to "Amazon", "6837E9" to "Amazon", "747548" to "Amazon",
        "002272" to "Ubiquiti", "788A20" to "Ubiquiti", "F09FC2" to "Ubiquiti",
        "44D9E7" to "Ubiquiti", "0418D6" to "Ubiquiti", "802AA8" to "Ubiquiti",
        "001132" to "Synology", "D8A01D" to "Espressif", "240AC4" to "Espressif",
        "A4CF12" to "Espressif", "30AEA4" to "Espressif", "84CCA8" to "Espressif",
        "B8E856" to "Roku", "D83134" to "Roku", "AC3A7A" to "Roku",
        "5CF370" to "TCL", "B0C559" to "TCL", "40B076" to "TCL",
        "F866F2" to "Intel", "8086F2" to "Intel", "001E64" to "Intel",
        "3C970E" to "Intel", "A0C589" to "Intel", "001F3B" to "Intel",
        "001B21" to "Intel", "001E65" to "Intel", "001F3C" to "Intel",
        "000F66" to "Cisco", "001B0D" to "Cisco", "0018E7" to "Cisco",
        "001D45" to "Cisco", "00259C" to "Cisco", "001F9E" to "Cisco",
        "001E13" to "Cisco", "001F6D" to "Cisco", "001D7E" to "Cisco-Linksys",
        "001839" to "Cisco-Linksys", "002129" to "Cisco-Linksys",
        "C0C1C0" to "Cisco-Linksys", "D0577B" to "eero", "F8BBBF" to "eero",
        "00E04C" to "Realtek", "525400" to "QEMU/KVM", "001C42" to "Parallels",
        "080027" to "VirtualBox", "001018" to "Broadcom",
        "001E58" to "D-Link", "001195" to "D-Link", "1C7EE5" to "D-Link",
        "28107B" to "D-Link", "C8BE19" to "D-Link", "00179A" to "D-Link",
        "001CF0" to "D-Link", "001E90" to "D-Link", "0022B0" to "D-Link",
        "002586" to "TP-Link", "E894F6" to "TP-Link", "14CC20" to "TP-Link",
        "C025E9" to "TP-Link", "F81A67" to "TP-Link", "30B5C2" to "TP-Link",
        "50C7BF" to "TP-Link", "AC84C6" to "TP-Link", "60A44C" to "ASUSTek",
        "1C872C" to "ASUSTek", "50465D" to "ASUSTek", "AC9E17" to "ASUSTek",
        "2C4D54" to "ASUSTek", "485B39" to "ASUSTek", "E03F49" to "ASUSTek",
        "204E7F" to "Netgear", "6CB0CE" to "Netgear", "A021B7" to "Netgear",
        "E091F5" to "Netgear", "8C3BAD" to "Netgear", "A42BB0" to "Netgear",
        "002332" to "Apple", "002436" to "Apple", "002608" to "Apple",
        "001E52" to "Apple", "001FF3" to "Apple", "6C709F" to "Apple",
        "D4619D" to "Apple", "C8E0EB" to "Apple", "0017F2" to "Apple",
        "001EC2" to "Apple", "002312" to "Apple",
    )
    /** BLE company ID (manufacturerSpecificData key) -> maker. */
    fun companyName(id: Int): String = when (id) {
        0x004C -> "Apple"; 0x0006 -> "Microsoft"; 0x0075 -> "Samsung"
        0x00E0 -> "Google"; 0x000F -> "Broadcom"; 0x001D -> "Qualcomm"
        0x0059 -> "Nordic"; 0x02E5 -> "Espressif"; 0x0499 -> "Ruuvi"
        0x0157 -> "Huami/Amazfit"; 0x038F -> "Xiaomi"; 0x01DA -> "Logitech"
        0x0087 -> "Garmin"; 0x0171 -> "Amazon"; 0x01B1 -> "Sony"
        0x0002 -> "Intel"; 0x0056 -> "Sony Ericsson"; 0x00C4 -> "LG"
        0x0310 -> "Meta"; 0x02B2 -> "Google (Nest)"; 0x004F -> "Huawei"
        0x07D0 -> "Tile"; 0x0133 -> "Tile"; 0x0E2C -> "Samsung SmartThings"
        else -> "company 0x%04X".format(id)
    }
    /** Short BLE service UUID -> assigned name. */
    fun serviceName(short: String): String = when (short.lowercase()) {
        "1800" -> "Generic Access"; "1801" -> "Generic Attribute"
        "1802" -> "Immediate Alert"; "1803" -> "Link Loss"
        "1804" -> "Tx Power"; "1805" -> "Current Time"
        "1808" -> "Glucose"; "1809" -> "Health Thermometer"
        "180a" -> "Device Information"; "180d" -> "Heart Rate"
        "180f" -> "Battery"; "1810" -> "Blood Pressure"
        "1812" -> "HID"; "1813" -> "Scan Parameters"
        "1814" -> "Running Speed/Cadence"; "1816" -> "Cycling Speed/Cadence"
        "1818" -> "Cycling Power"; "1819" -> "Location/Navigation"
        "181a" -> "Environmental Sensing"; "181b" -> "Body Composition"
        "181c" -> "User Data"; "181d" -> "Weight Scale"
        "181e" -> "Bond Management"; "181f" -> "Continuous Glucose"
        "1820" -> "Internet Protocol Support"; "1821" -> "Indoor Positioning"
        "1822" -> "Pulse Oximeter"; "1823" -> "HTTP Proxy"
        "1824" -> "Transport Discovery"; "1825" -> "Object Transfer"
        "1826" -> "Fitness Machine"; "1827" -> "Mesh Provisioning"
        "1828" -> "Mesh Proxy"; "1829" -> "Reconnection Config"
        "183a" -> "Insulin Delivery"; "183b" -> "Binary Sensor"
        "183c" -> "Emergency Config"; "183d" -> "Authorization Control"
        "183e" -> "Physical Activity Monitor"; "183f" -> "Elapsed Time"
        "1840" -> "Generic Health Sensor"; "1843" -> "Audio Input Control"
        "1844" -> "Volume Control"; "1845" -> "Volume Offset Control"
        "1846" -> "Coordinated Set ID"; "1847" -> "Device Time"
        "1848" -> "Media Control"; "1849" -> "Generic Media Control"
        "184a" -> "Constant Tone Extension"; "184b" -> "Telephone Bearer"
        "184c" -> "Generic Telephone Bearer"; "184d" -> "Microphone Control"
        "184e" -> "Audio Stream Control"; "184f" -> "Broadcast Audio Scan"
        "1850" -> "Published Audio Capabilities"; "1851" -> "Basic Audio Announcement"
        "1852" -> "Broadcast Audio Announcement"; "1853" -> "Common Audio"
        "1854" -> "Hearing Access"; "1855" -> "Telephony/Media Audio"
        "1856" -> "Public Broadcast Announcement"
        "fe9f" -> "Google Fast Pair"; "fd6f" -> "Exposure Notification"
        "feaa" -> "Eddystone"; "fe2c" -> "Google Fast Pair (legacy)"
        "fdaa" -> "Exposure Notification"; "fd5a" -> "Samsung"
        "fd69" -> "Samsung"; "fd70" -> "Samsung"; "fd71" -> "Samsung"
        "fe78" -> "Samsung"; "fe79" -> "Samsung"; "fe95" -> "Xiaomi"
        "fee7" -> "Xiaomi/Tencent"; "fe0f" -> "Philips"; "fe03" -> "Amazon"
        "fe00" -> "Amazon"; "febe" -> "Bose"; "febc" -> "Disney"
        "feba" -> "Tencent"; "feb9" -> "LG"; "feb8" -> "Facebook/Meta"
        "feb7" -> "Facebook/Meta"; "feb6" -> "Facebook/Meta"
        "fea0" -> "Google"; "fea1" -> "Google"; "fea9" -> "Savant"
        "feae" -> "Nokia"; "feaf" -> "Nest"; "feb0" -> "Nest"
        "feb1" -> "Electronics Tomorrow"; "feb2" -> "Microsoft"
        "feb3" -> "Tencent"; "feb4" -> "Wyze"; "feb5" -> "Wyze"
        "fec0" -> "KDDI"; "fec1" -> "KDDI"; "fec2" -> "Blue Spark"
        "fec3" -> "360fly"; "fec4" -> "PLUS Location"; "fec5" -> "Realtek"
        "fec6" -> "Kocomojo"; "fec7" -> "Apple"; "fec8" -> "Apple"
        "fec9" -> "Apple"; "feca" -> "Apple"; "fecb" -> "Apple"
        "fecc" -> "Apple"; "fecd" -> "Apple"; "fece" -> "Apple"
        "fecf" -> "Apple"; "fed0" -> "Apple"; "fed1" -> "Apple"
        "fed2" -> "Apple"; "fed3" -> "Apple"; "fed4" -> "Apple"
        "fed5" -> "Plantronics"; "fed6" -> "Broadcom"; "fed7" -> "Broadcom"
        "fed8" -> "Google"; "fed9" -> "Pebble"; "feda" -> "ISSC"
        "fedb" -> "Perka"; "fedc" -> "Jawbone"; "fedd" -> "Jawbone"
        "fede" -> "Coin"; "fedf" -> "Design SHIFT"; "fee0" -> "Anhui Huami"
        "fee1" -> "Anhui Huami"; "fee2" -> "Anki"; "fee3" -> "Anki"
        "fee4" -> "Nordic"; "fee5" -> "Nordic"; "fee6" -> "Silvair"
        "fee8" -> "Quintic"; "fee9" -> "Quintic"; "feea" -> "Swirl Networks"
        "feeb" -> "Swirl Networks"; "feec" -> "Tile"; "feed" -> "Tile"
        "feee" -> "GlucoMe"; "feef" -> "Polar"; "fef0" -> "Intel"
        "fef1" -> "CSR"; "fef2" -> "CSR"; "fef3" -> "Google"
        "fef4" -> "Google"; "fef5" -> "Dialog"; "fef6" -> "Wicentric"
        "fef7" -> "Aplix"; "fef8" -> "Aplix"; "fef9" -> "PayPal"
        "fefa" -> "PayPal"; "fefb" -> "Telit"; "fefc" -> "Gimbal"
        "fefd" -> "Gimbal"; "fefe" -> "GN Netcom"; "feff" -> "GN Netcom"
        else -> "service $short"
    }
    fun shortUuid(uuid: String): String =
        if (uuid.length >= 8) uuid.substring(4, 8).lowercase() else uuid.lowercase()
    fun serviceList(uuids: List<String>): String =
        uuids.joinToString(", ") { "${shortUuid(it)} ${serviceName(shortUuid(it))}" }
    /** AD flags byte decode (advertiseFlags). */
    fun advFlags(f: Int): String {
        if (f < 0) return ""
        val parts = mutableListOf<String>()
        if (f and 0x01 != 0) parts += "LE-limited-discoverable"
        if (f and 0x02 != 0) parts += "LE-general-discoverable"
        if (f and 0x04 != 0) parts += "BR/EDR-not-supported"
        if (f and 0x08 != 0) parts += "LE+BR/EDR-controller"
        if (f and 0x10 != 0) parts += "LE+BR/EDR-host"
        return "0x%02X".format(f) + if (parts.isEmpty()) "" else
            " (" + parts.joinToString(", ") + ")"
    }
    /** Appearance (AD 0x19 / GATT 2a01) category decode. */
    fun appearanceLabel(a: Int): String {
        if (a < 0) return ""
        val cat = a shr 6; val sub = a and 0x3F
        val name = when (cat) {
            0 -> "unknown"; 1 -> "phone"; 2 -> "computer"; 3 -> "watch"
            4 -> "clock"; 5 -> "display"; 6 -> "remote control"
            7 -> "eye glasses"; 8 -> "tag"; 9 -> "keyring"
            10 -> "media player"; 11 -> "barcode scanner"
            12 -> "thermometer"; 13 -> "heart-rate sensor"
            14 -> "blood-pressure"; 15 -> "HID"
            16 -> "glucose meter"; 17 -> "running/walking sensor"
            18 -> "cycling"; 19 -> "control device"
            20 -> "network device"; 21 -> "sensor"
            22 -> "light fixture"; 23 -> "fan"; 24 -> "HVAC"
            25 -> "air conditioning"; 26 -> "humidifier"; 27 -> "heating"
            28 -> "access control"; 29 -> "motorized device"
            30 -> "power device"; 31 -> "light source"
            32 -> "window covering"; 33 -> "audio sink"
            34 -> "audio source"; 35 -> "motorized vehicle"
            36 -> "domestic appliance"; 37 -> "wearable audio"
            38 -> "aircraft"; 39 -> "AV equipment"; 40 -> "display equipment"
            41 -> "hearing aid"; 42 -> "gaming"; 43 -> "signage"
            44 -> "pulse oximeter"; 45 -> "weight scale"
            46 -> "personal mobility"; 47 -> "continuous glucose"
            48 -> "insulin pump"; 49 -> "medication delivery"
            50 -> "spirometer"; 51 -> "outdoor sports"
            else -> "category $cat"
        }
        val hidSub = if (cat == 15) when (sub) {
            1 -> " keyboard"; 2 -> " mouse"; 3 -> " joystick"
            4 -> " gamepad"; 5 -> " digitizer tablet"; 6 -> " card reader"
            7 -> " digital pen"; 8 -> " barcode scanner"; else -> ""
        } else ""
        return "$a ($name$hidSub)"
    }
    /** Common LAN port -> service guess (labelled guess, banner wins). */
    fun portService(p: Int): String = when (p) {
        21 -> "ftp"; 22 -> "ssh"; 23 -> "telnet"; 25 -> "smtp"
        53 -> "dns"; 80 -> "http"; 110 -> "pop3"; 111 -> "rpcbind"
        135 -> "msrpc"; 139 -> "netbios"; 143 -> "imap"; 443 -> "https"
        445 -> "smb"; 515 -> "lpd"; 548 -> "afp"; 554 -> "rtsp"
        631 -> "ipp"; 993 -> "imaps"; 995 -> "pop3s"; 1080 -> "socks"
        1883 -> "mqtt"; 1900 -> "ssdp"; 2049 -> "nfs"; 3000 -> "http-alt"
        3306 -> "mysql"; 3389 -> "rdp"; 5000 -> "upnp/http"
        5060 -> "sip"; 5353 -> "mdns"; 5432 -> "postgres"
        5555 -> "adb"; 5900 -> "vnc"; 6379 -> "redis"
        7000 -> "airplay"; 8008 -> "chromecast"; 8009 -> "chromecast-tls"
        8022 -> "ssh-termux"; 8080 -> "http-alt"; 8081 -> "http-alt"
        8443 -> "https-alt"; 8787 -> "core-receiver"
        8795 -> "termux-mcp"; 8888 -> "http-alt"; 9100 -> "jetdirect"
        10000 -> "webmin"; 18888 -> "retired-cam-share"; 18889 -> "retired-cam-site"
        27015 -> "steam"; 32400 -> "plex"; 47821 -> "core-bridge"
        49152 -> "upnp-ephemeral"; 62078 -> "iphone-sync"
        else -> "port$p"
    }
    /** v4.1.33 Best-guess device type from open ports + OUI vendor, so a
     *  bare IP says WHAT it likely is and WHY. Heuristic only, no payload. */
    fun deviceGuess(ports: List<Int>, vendor: String): String {
        val has = { p: Int -> p in ports }
        val type = when {
            has(554) -> "IP camera / NVR"
            has(9100) || has(515) || has(631) -> "printer"
            has(8008) || has(8009) || has(7000) -> "Chromecast / Google TV / AirPlay"
            has(32400) -> "Plex media server"
            has(445) || has(139) || has(548) || has(2049) -> "NAS / file server / PC"
            has(62078) -> "iPhone / iPad"
            has(5555) -> "Android / dev device (ADB open)"
            has(1883) -> "IoT / MQTT hub"
            has(53) && (has(80) || has(443)) -> "router / DNS appliance"
            has(23) -> "legacy IoT / router (telnet open)"
            has(3389) || has(5900) -> "remote-desktop host (PC)"
            has(22) || has(8022) -> "server / SBC (SSH)"
            has(80) || has(443) || has(8080) || has(8081) -> "web-serving device"
            ports.isEmpty() -> "host (no common ports open)"
            else -> "network host"
        }
        val vend = if (vendor.isBlank() || vendor.lowercase().startsWith("unknown"))
            "" else " · $vendor"
        val why = if (ports.isEmpty()) "" else
            " · open " + ports.take(6).joinToString(",") { "$it/${portService(it)}" }
        return type + vend + why
    }

    val LAN_PORTS = listOf(21, 22, 23, 53, 80, 135, 139, 443, 445,
        515, 548, 554, 631, 1883, 2049, 3000, 3306, 3389, 5000, 5060,
        5432, 5555, 5900, 6379, 7000, 8008, 8009, 8022, 8080, 8081,
        8443, 8787, 8795, 8888, 9100, 32400, 47821)
    fun portsText(open: List<Int>): String =
        if (open.isEmpty()) "none of ${LAN_PORTS.size} probed open"
        else open.joinToString(", ") { "$it/${portService(it)}" }

    /** Every signal, every field, one report. filter: all|ble|wifi|lan|cell|mdns|ssdp|classic */
    fun report(signals: List<Signal>, filter: String = "all"): String {
        val want = filter.lowercase().trim()
        val rows = signals.filter { s ->
            want in listOf("", "all") || when (want) {
                "ble", "bluetooth", "classic" -> s.source == Source.BLE
                "wifi", "wi-fi" -> s.source == Source.WIFI
                "lan" -> s.source == Source.LAN
                "cell" -> s.source == Source.CELL
                "mdns" -> s.source == Source.MDNS
                "ssdp", "upnp" -> s.source == Source.SSDP
                "tailnet", "verde", "tv" -> s.source in
                    listOf(Source.TAILSCALE, Source.VERDE, Source.TV)
                else -> true
            }
        }.sortedWith(compareBy<Signal> { it.source.name }
            .thenByDescending { it.rssi ?: -999 })
        if (rows.isEmpty())
            return "ENUM $want: 0 rows — run scan first (Refresh), " +
                "Bluetooth+Location+Wi-Fi ON"
        val counts = rows.groupBy { it.source }.entries
            .joinToString(" · ") { "${it.key} ${it.value.size}" }
        return "FULL ENUMERATION $want: ${rows.size} rows · $counts\n" +
            rows.joinToString("\n") { s ->
                "[${s.source}] ${s.label}" +
                    (s.rssi?.let { " · $it dBm" } ?: "") +
                    " · id ${s.id} · conf ${s.confidence}%" +
                    (if (s.approved) " · mine" else "") +
                    "\n  detail: ${s.detail}" +
                    if (s.fields.isEmpty()) "\n  (no extra fields this lane)"
                    else "\n" + fieldText(s.fields)
            }
    }
    fun signalsJson(signals: List<Signal>): String =
        signals.joinToString(",", "[", "]") { s ->
            val f = s.fields.joinToString(",") {
                "\"${BleExportLogic.esc(it.first)}\":" +
                    "\"${BleExportLogic.esc(it.second)}\"" }
            "{\"source\":\"${s.source}\",\"id\":\"${BleExportLogic.esc(s.id)}\"," +
                "\"label\":\"${BleExportLogic.esc(s.label)}\"," +
                "\"detail\":\"${BleExportLogic.esc(s.detail)}\"," +
                "\"rssi\":${s.rssi?.toString() ?: "null"}," +
                "\"confidence\":${s.confidence},\"approved\":${s.approved}," +
                "\"last_seen\":${s.lastSeen},\"fields\":{$f}}"
        }
}
