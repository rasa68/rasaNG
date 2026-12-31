package com.v2ray.ang.core

import com.v2ray.ang.dto.V2rayConfig.OutboundBean
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CoreOutboundBuilderDialModeTest {

    @Test
    fun blankDialModeLeavesStreamSettingsAndSockoptUntouched() {
        val outbound = OutboundBean(protocol = "wireguard")
        CoreOutboundBuilder.applyDialMode(outbound, ProfileItem.create(EConfigType.WIREGUARD).apply {
            dialMode = "   "
        })
        assertNull(outbound.streamSettings)

        val stream = OutboundBean.StreamSettingsBean(network = "tcp")
        val tcpOutbound = OutboundBean(protocol = "vless", streamSettings = stream)
        CoreOutboundBuilder.applyDialMode(tcpOutbound, ProfileItem.create(EConfigType.VLESS).apply {
            dialMode = null
        })
        assertNull(tcpOutbound.streamSettings?.sockopt)
    }

    @Test
    fun applyDialModeTrimsAndPreservesExistingSockoptFields() {
        val stream = OutboundBean.StreamSettingsBean(
            network = "ws",
            sockopt = OutboundBean.StreamSettingsBean.SockoptBean(
                dialerProxy = "upstream",
                domainStrategy = "UseIP"
            )
        )
        val outbound = OutboundBean(protocol = "vless", streamSettings = stream)

        CoreOutboundBuilder.applyDialMode(outbound, ProfileItem.create(EConfigType.VLESS).apply {
            dialMode = "  Decoy222.auto.example.com  "
        })

        val sockopt = requireNotNull(outbound.streamSettings?.sockopt)
        assertEquals("ws", outbound.streamSettings?.network)
        assertEquals("upstream", sockopt.dialerProxy)
        assertEquals("UseIP", sockopt.domainStrategy)
        assertEquals("Decoy222.auto.example.com", sockopt.dialMode)
    }

    @Test
    fun applyDialModeCreatesNullNetworkStreamSettingsWhenMissing() {
        val outbound = OutboundBean(protocol = "wireguard")

        CoreOutboundBuilder.applyDialMode(outbound, ProfileItem.create(EConfigType.WIREGUARD).apply {
            dialMode = "oob.0"
        })

        val stream = requireNotNull(outbound.streamSettings)
        assertNull(stream.network)
        assertEquals("oob.0", stream.sockopt?.dialMode)
    }

    @Test
    fun convertAppliesDialModeForWireguardAndVless() {
        val vlessProfile = ProfileItem.create(EConfigType.VLESS).apply {
            server = "1.2.3.4"
            serverPort = "443"
            password = "11111111-1111-1111-1111-111111111111"
            network = "tcp"
            security = "tls"
            sni = "example.com"
            dialMode = "Decoy222.auto.chatgpt.com"
        }
        val vlessOutbound = CoreOutboundBuilder.convert(vlessProfile)
        assertNotNull(vlessOutbound)
        assertEquals("Decoy222.auto.chatgpt.com", vlessOutbound?.streamSettings?.sockopt?.dialMode)

        val wgProfile = ProfileItem.create(EConfigType.WIREGUARD).apply {
            server = "1.2.3.4"
            serverPort = "51820"
            secretKey = "c2VjcmV0"
            publicKey = "cHVibGlj"
            localAddress = "172.16.0.2/32"
            dialMode = "ttl.10"
        }
        val wgOutbound = CoreOutboundBuilder.convert(wgProfile)
        assertNotNull(wgOutbound)
        assertNull(wgOutbound?.streamSettings?.network)
        assertEquals("ttl.10", wgOutbound?.streamSettings?.sockopt?.dialMode)
    }
}
