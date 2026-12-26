package com.example.secmon.core

/** Unified plain-English advice + recommended action for every analyzer finding,
 *  so each section's rows can expand with the same "what it means / what to do"
 *  detail. Falls back to AppAnalyzer.advice (APK checks) then a generic line. */
object SecAdvice {
    fun forCheck(name: String): String {
        if (name.startsWith("verde reachable"))
            return "Whether verde answers over Tailscale from where you are. If yes, your exit node and mesh services work off-LAN. If no, Tailscale is down on this phone or on verde — reconnect it (Tailscale app) so you have a trusted tunnel to route through."
        return forName(name)
    }
    private fun forName(name: String): String = when (name) {
        // ---- Away / hostile-network ----
        "Network location" ->
            "Whether you're on your own LAN or an untrusted network. Away from home, treat the network as hostile: assume the Wi-Fi operator can see and tamper with anything that isn't tunnelled or end-to-end encrypted."
        "Encrypted tunnel (VPN)" ->
            "On an untrusted network, route everything through verde: open Tailscale, enable it, and pick verde as your exit node. Then all traffic egresses through your home line instead of the local Wi-Fi, which only sees encrypted Tailscale packets."
        "Captive portal" ->
            "A login/splash page the network forces before internet access. Portals can harvest anything you type — never enter real account passwords. If you must accept terms, do it, then bring up the verde tunnel before anything sensitive."
        "Cleartext (HTTP) allowed" ->
            "Whether unencrypted HTTP is permitted system-wide. On hostile Wi-Fi, cleartext is readable and injectable by the operator. Prefer HTTPS-only apps, and the verde tunnel removes the exposure entirely."
        "Private DNS (DoT)" ->
            "Encrypted DNS stops the local network from seeing or tampering with your lookups. Set a provider in Settings ▸ Network ▸ Private DNS, or rely on the verde tunnel which carries DNS inside it."
        // ---- Device integrity ----
        "USB debugging (ADB)", "Wireless debugging" ->
            "Debugging access to the device. Leave OFF unless you're actively developing — someone on USB or the LAN can use it to pull data or install apps. Turn off in Settings ▸ Developer options."
        "Developer options" ->
            "Not dangerous by itself, but it's where debugging and mock-location live. Turn it off if you're not developing."
        "Play Protect verify-apps" ->
            "Android's scan of apps at install time. If disabled, sideloaded malware installs unchecked. Re-enable: Play Store ▸ profile ▸ Play Protect ▸ settings."
        "Device/Profile owner (MDM)" ->
            "A device/profile owner has FULL control — policy, remote wipe, cert install, app management. Legit for a company phone; if you didn't enroll it, it's a takeover. Back up, then factory-reset."
        "Device-admin apps" ->
            "Device-admin apps can lock, wipe, or enforce policy. Find-My-Device is normal; remove any you don't recognize in Settings ▸ Security ▸ Device admin apps."
        "User CA certificates" ->
            "A user-installed Certificate Authority can decrypt your HTTPS (man-in-the-middle / man-in-the-browser). Unless you added it on purpose (e.g. a debug proxy), remove it: Settings ▸ Security ▸ Encryption & credentials ▸ Trusted credentials ▸ USER."
        "Active VPN" ->
            "A VPN routes all traffic through another server. Expected if it's your Tailscale; if you didn't start one, something may be tunneling or inspecting your traffic."
        "Accessibility services" ->
            "Accessibility can read everything on screen and act for you — essential for real assistive apps, and a favorite of malware/overlay attacks. Disable any you don't explicitly use: Settings ▸ Accessibility."
        "Build signing" ->
            "Official builds are signed with release-keys. 'test-keys' means a custom/unofficial ROM, which can carry backdoors or weakened security."
        "Verified boot" ->
            "Android Verified Boot. Green = locked & stock. Yellow = custom OS with its own keys. Orange = bootloader UNLOCKED (physical access can modify the OS). Red = tampered. Re-lock the bootloader to get green."
        "ro.debuggable" ->
            "A normal user build is 0. 1 means a userdebug/eng build where any app can be debugged — much weaker app isolation."
        "SELinux" ->
            "SELinux enforcing is the kernel's mandatory access control. Permissive = that protection is off — a strong sign of tampering or a custom ROM."
        "Root indicators" ->
            "Root (su / Magisk) gives full control of the device. Fine if it's yours and intentional; a total compromise if it isn't."
        // ---- DNS ----
        "Private DNS (encrypted)" ->
            "Encrypted DNS (DoT) stops on-path tampering of your lookups. Set a provider in Settings ▸ Network ▸ Private DNS ▸ hostname (e.g. one.one.one.one)."
        "NXDOMAIN hijack test" ->
            "A domain that can't exist should fail to resolve. If it returns an IP, your DNS is rogue — redirecting or landing-paging your traffic."
        "Active DNS servers" ->
            "Which resolver you're actually using. Public known-good resolvers, your gateway, or Tailscale MagicDNS are fine; an unexpected external IP means someone may have set your DNS."
        // ---- Router ----
        "UPnP / IGD (auto port-forwarding)" ->
            "UPnP lets apps (and malware) open ports to the internet with no prompt. Turn it OFF in the router unless a device genuinely needs it."
        "Telnet admin (23/2323)" ->
            "Telnet is plaintext remote admin and a top worm target (Mirai-class). Disable it on the router."
        "TR-069 remote mgmt (7547)" ->
            "An ISP remote-management port that's been exploited repeatedly. OK only if your ISP requires it; otherwise firewall it."
        "Admin panel" ->
            "The router's web admin. Keep it off plain HTTP, never expose it to the internet (WAN), and change the default password."
        // ---- Gateway / AP ----
        "SSID (network name)" ->
            "The Wi-Fi name. Baseline it; connecting to a look-alike SSID is a classic evil-twin trap."
        "BSSID (AP MAC)" ->
            "The MAC address of the access point you're on. If the network name stays the same but this changes, you may be on an evil-twin / rogue AP."
        "Gateway" ->
            "Your router's LAN address. A sudden change can mean a rogue DHCP server handed you a fake gateway to route your traffic."
        "DHCP server" ->
            "What assigned your network settings. If this isn't your router, a rogue DHCP server may be redirecting you."
        else -> AppAnalyzer.advice(name)
    }
}
