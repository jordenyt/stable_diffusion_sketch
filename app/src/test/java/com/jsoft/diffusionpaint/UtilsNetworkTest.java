package com.jsoft.diffusionpaint;

import com.jsoft.diffusionpaint.helper.Utils;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UtilsNetworkTest {

    @Test
    public void isLocalNetworkUrl_detectsLanAndLoopbackHosts() {
        assertTrue(Utils.isLocalNetworkUrl("http://192.168.1.10:5000"));
        assertTrue(Utils.isLocalNetworkUrl("http://10.0.0.5:5000"));
        assertTrue(Utils.isLocalNetworkUrl("http://172.16.0.1:5000"));
        assertTrue(Utils.isLocalNetworkUrl("http://172.31.255.254:5000"));
        assertTrue(Utils.isLocalNetworkUrl("http://127.0.0.1:5000"));
        assertTrue(Utils.isLocalNetworkUrl("http://169.254.1.2:5000"));
        assertTrue(Utils.isLocalNetworkUrl("http://localhost:5000"));
        assertTrue(Utils.isLocalNetworkUrl("http://myserver.local:5000"));
        assertTrue(Utils.isLocalNetworkUrl("http://comfy.lan:5000"));
        assertTrue(Utils.isLocalNetworkUrl("http://nas.home.arpa:5000"));
        assertTrue(Utils.isLocalNetworkUrl("http://[::1]:5000"));
        assertTrue(Utils.isLocalNetworkUrl("http://[fe80::1]:5000"));
        assertTrue(Utils.isLocalNetworkUrl("http://[fd00::1]:5000"));
    }

    @Test
    public void isLocalNetworkUrl_rejectsPublicAndInvalidUrls() {
        assertFalse(Utils.isLocalNetworkUrl("http://172.32.0.1:5000"));
        assertFalse(Utils.isLocalNetworkUrl("http://172.15.255.255:5000"));
        assertFalse(Utils.isLocalNetworkUrl("https://example.com"));
        assertFalse(Utils.isLocalNetworkUrl("https://my-gateway.duckdns.org:5000"));
        assertFalse(Utils.isLocalNetworkUrl(""));
        assertFalse(Utils.isLocalNetworkUrl(null));
        assertFalse(Utils.isLocalNetworkUrl("not a url"));
    }
}
