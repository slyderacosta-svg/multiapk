package com.clashlocal.android
import org.junit.Test
import org.junit.Assert.*
class HudPolicyTest{
    @Test fun twoCompleteStrongReadings(){assertEquals("3346",HudPolicy.earlyAgreement(listOf("3346" to .97f,"3346" to .93f),true))}
    @Test fun clippedPrefixCannotWin(){assertNull(HudPolicy.earlyAgreement(listOf("334" to .99f,"334" to .98f),true))}
    @Test fun competingValueForcesFullPass(){assertNull(HudPolicy.earlyAgreement(listOf("3346" to .97f,"3346" to .93f,"3546" to .85f),true))}
    @Test fun singleReadingCannotStop(){assertNull(HudPolicy.earlyAgreement(listOf("1:26" to .99f),false))}
    @Test fun matchingClock(){assertEquals("1:26",HudPolicy.earlyAgreement(listOf("1:26" to .98f,"1:26" to .95f),false))}
}
