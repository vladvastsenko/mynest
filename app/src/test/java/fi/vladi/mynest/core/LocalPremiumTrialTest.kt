package fi.vladi.mynest.core

import org.junit.Assert.*
import org.junit.Test

class LocalPremiumTrialTest {
    private val start = TrialClock(1_000_000L, 50_000L, 4)

    @Test fun durationAndOfflineExpiry() {
        val record = TrialRecord(start)
        assertEquals(LOCAL_TRIAL_MS, record.remaining(start))
        val last = start.copy(wall=start.wall+LOCAL_TRIAL_MS-1, elapsed=start.elapsed+LOCAL_TRIAL_MS-1)
        assertEquals(1L, record.remaining(last))
        assertEquals(0L, record.remaining(last.copy(elapsed=last.elapsed+1)))
        assertEquals(AccessMode.PREMIUM, accessWithTrial(false,false,false,TestPlan.REAL,LocalTrial.ACTIVE))
        assertEquals(AccessMode.FREE_OFFLINE, accessWithTrial(false,false,false,TestPlan.REAL,LocalTrial.ENDED))
        assertEquals(AccessMode.FREE_ONLINE, accessWithTrial(true,false,false,TestPlan.REAL,LocalTrial.ENDED))
    }

    @Test fun rebootDoesNotResetTrialAndObservedRollbackClosesIt() {
        val record = TrialRecord(start, start.wall+500)
        val reboot = TrialClock(start.wall+1_000L, 2L, 5)
        assertEquals(LOCAL_TRIAL_MS-1_000L, record.remaining(reboot))
        assertEquals(0L, record.remaining(reboot.copy(wall=start.wall+499)))
    }

    @Test fun trialDoesNotDisplacePaidEntitlementOrDebugFree() {
        assertEquals(AccessMode.PREMIUM, accessWithTrial(false,true,false,TestPlan.REAL,LocalTrial.ENDED))
        assertEquals(AccessMode.FREE_OFFLINE, accessWithTrial(false,false,true,TestPlan.FREE,LocalTrial.ACTIVE))
        assertFalse(allowAdRequests(accessWithTrial(true,false,false,TestPlan.REAL,LocalTrial.ACTIVE),true,false,false,true))
    }
}
