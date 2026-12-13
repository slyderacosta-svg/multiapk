package com.clashlocal.android
import org.junit.Test
import org.junit.Assert.*
class PointMatchingTest{
    private fun p(x:Double,y:Double,name:String="archer",side:String="ally")=ReviewPoint(name,side,x,y)
    @Test fun onePredictionCannotMatchTwice(){assertEquals(1,PointMatching.count(listOf(p(.1,.1),p(.11,.1)),listOf(p(.1,.1))))}
    @Test fun wrongClassOrSideNeverMatches(){assertEquals(0,PointMatching.count(listOf(p(.1,.1)),listOf(p(.1,.1,"giant"),p(.1,.1,side="enemy"))))}
    @Test fun findsMaximumMatching(){assertEquals(2,PointMatching.count(listOf(p(.13,.1),p(.1,.1)),listOf(p(.11,.1),p(.17,.1))))}
    @Test fun distantPointsDoNotMatch(){assertEquals(0,PointMatching.count(listOf(p(.1,.1)),listOf(p(.4,.4))))}
}
