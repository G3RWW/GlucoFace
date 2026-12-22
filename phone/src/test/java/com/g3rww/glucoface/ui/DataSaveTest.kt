package com.g3rww.glucoface.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Data tab saves by itself (3.3), so it must never save a bad range or address. */
class DataSaveTest {

    @Test fun ranges() {
        assertTrue(DataPage.validRange(70.0, 180.0))
        assertTrue(DataPage.validRange(40.0, 400.0))
        assertFalse(DataPage.validRange(null, 180.0))
        assertFalse(DataPage.validRange(70.0, null))
        assertFalse(DataPage.validRange(180.0, 70.0))
        assertFalse(DataPage.validRange(100.0, 100.0))
        assertFalse(DataPage.validRange(39.0, 180.0))
        assertFalse(DataPage.validRange(70.0, 401.0))
    }

    @Test fun addresses() {
        assertTrue(DataPage.validAddress(""))
        assertTrue(DataPage.validAddress("https://my-site.example"))
        assertTrue(DataPage.validAddress("http://192.168.1.5:1337"))
        assertFalse(DataPage.validAddress("my-site.example"))
        assertFalse(DataPage.validAddress("https://"))
        assertFalse(DataPage.validAddress("ftp://my-site.example"))
        assertFalse(DataPage.validAddress("https://my site.example"))
    }
}
