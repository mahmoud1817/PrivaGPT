package com.privagpt.mobile.features.taskplanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class TaskPlannerEngineTest {

    @Test
    fun `parses urgent due tags filters quadrants and computes progress cleanly`() {
        val t1 = TaskPlannerEngine.parseQuickTask("!عاجل تسليم التقرير اليوم", 10L)!!
        val t2 = TaskPlannerEngine.parseQuickTask("مراجعة الكتاب لاحقاً", 20L)!!
        assertEquals(EisenhowerQuadrant.URGENT_IMPORTANT, t1.quadrant)
        assertEquals("اليوم", t1.dueHint)
        assertEquals(EisenhowerQuadrant.LATER, t2.quadrant)

        val list = listOf(t1.copy(completed = true), t2)
        assertEquals(50, TaskPlannerEngine.completionPercent(list))
        assertEquals(1, TaskPlannerEngine.filterTasks(list, TaskFilter.ACTIVE, null).size)

        val roundtrip = TaskPlannerEngine.decodeList(TaskPlannerEngine.encodeList(list))
        assertEquals(2, roundtrip.size)
        assertNotNull(roundtrip.first().id)
    }
}
