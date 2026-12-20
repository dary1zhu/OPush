package com.coloros.mcs;

import static org.junit.Assert.*;
import org.junit.Test;

public class ServiceRegionTest {
    @Test public void mapsOfficialRegionFamiliesAndFlags() {
        var cn = ServiceRegion.resolve("cn");
        assertEquals("CN", cn.code);
        assertEquals("🇨🇳", cn.flag);
        assertEquals(ServiceRegion.Family.CN, cn.family);
        assertEquals("httpdns-push-cn.heytapmobi.com", cn.httpDnsHost);

        var us = ServiceRegion.resolve("US");
        assertEquals("🇺🇸", us.flag);
        assertEquals(ServiceRegion.Family.OVERSEAS, us.family);
        assertEquals("httpdns-push.heytapmobile.com", us.httpDnsHost);

        var india = ServiceRegion.resolve("IN");
        assertEquals("🇮🇳", india.flag);
        assertEquals(ServiceRegion.Family.OVERSEAS, india.family);

        var france = ServiceRegion.resolve("FR");
        assertEquals("🇫🇷", france.flag);
        assertEquals(ServiceRegion.Family.EUROPE, france.family);
        assertEquals("httpdns-euex-push.heytapmobile.com", france.httpDnsHost);

        var europe = ServiceRegion.resolve("EUEX");
        assertEquals("🇪🇺", europe.flag);
        assertEquals(ServiceRegion.Family.EUROPE, europe.family);
    }

    @Test public void unknownCodesUseOverseasGenericWithoutClaimingSupport() {
        var unknown = ServiceRegion.resolve("");
        assertEquals("OTHER", unknown.code);
        assertEquals("🌐", unknown.flag);
        assertEquals(ServiceRegion.Family.OVERSEAS, unknown.family);
        assertTrue(unknown.endpointDescription().contains("待本区联调"));
    }
}
