package com.multiapk.local
import org.junit.Assert.*
import org.junit.Test
class CloneNamesTest {
    @Test fun distinct() {
        assertEquals(4, (1..4).map { CloneNames.packageFor("com.example.app", it) }.toSet().size)
        assertEquals("com.example.app.multiapk.c1", CloneNames.packageFor("com.example.app", 1))
    }
    @Test fun classes() {
        assertEquals("com.example.app.Main", CloneNames.className("com.example.app", ".Main"))
        assertEquals("com.example.app.Main", CloneNames.className("com.example.app", "Main"))
        assertEquals("android.app.Application", CloneNames.className("com.example.app", "android.app.Application"))
    }
    @Test fun permissions() {
        assertEquals("com.new.app.provider", CloneNames.localName("com.old.app","com.new.app","com.old.app.provider"))
        assertEquals("android.permission.INTERNET", CloneNames.localName("com.old.app","com.new.app","android.permission.INTERNET"))
    }
    @Test(expected=IllegalArgumentException::class) fun invalidSlot() { CloneNames.packageFor("com.example.app", 0) }
}
