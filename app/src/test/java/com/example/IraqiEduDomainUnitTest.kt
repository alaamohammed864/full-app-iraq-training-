package com.example

import com.example.core.designsystem.BottomNavTab
import com.example.data.repository.IraqiEduRepository
import com.example.data.repository.VerifiedCurriculumQuestions
import com.example.domain.model.IraqiCurriculumRules
import com.example.domain.model.QuestionType
import com.example.navigation.AppRoutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IraqiEduDomainUnitTest {

    @Test
    fun `all 12 question types and 7 grades taxonomy match Iraqi education spec`() {
        assertEquals(12, QuestionType.entries.size)
        assertEquals(5, BottomNavTab.entries.size)

        // Primary grade 6 and Intermediate 1-3 do not require branch split
        assertFalse(IraqiCurriculumRules.requiresBranchSelection("G06_PRI"))
        assertFalse(IraqiCurriculumRules.requiresBranchSelection("G01_INT"))
        assertFalse(IraqiCurriculumRules.requiresBranchSelection("G02_INT"))
        assertFalse(IraqiCurriculumRules.requiresBranchSelection("G03_INT"))

        // Preparatory 4, 5, 6 require dynamic branch selection
        assertTrue(IraqiCurriculumRules.requiresBranchSelection("G04_PRE"))
        assertTrue(IraqiCurriculumRules.requiresBranchSelection("G05_PRE"))
        assertTrue(IraqiCurriculumRules.requiresBranchSelection("G06_PRE"))

        assertEquals(2, IraqiCurriculumRules.branchesForGrade("G04_PRE").size)
        assertEquals(4, IraqiCurriculumRules.branchesForGrade("G06_PRE").size)
    }

    @Test
    fun `verified curriculum practice questions contain explicit provenance and valid options`() {
        assertTrue(VerifiedCurriculumQuestions.bank.size >= 15)
        VerifiedCurriculumQuestions.bank.forEach { q ->
            assertTrue("Question ${q.id} must have >=2 options", q.options.size >= 2)
            assertEquals("Question ${q.id} must have exactly 1 correct option", 1, q.options.count { it.isCorrect })
            assertTrue("Question ${q.id} must have source attribution", q.sourceLabel.isNotBlank())
        }
        val bioQuestions = VerifiedCurriculumQuestions.questionsFor("G06_PRE", "SCIENTIFIC", "BIOLOGY")
        assertTrue(bioQuestions.isNotEmpty())
    }

    @Test
    fun `route helpers and grade labels produce valid Iraqi routes`() {
        assertEquals("grade_selection/PREPARATORY", AppRoutes.gradeSelection("PREPARATORY"))
        assertEquals("branch_selection/PREPARATORY/G06_PRE", AppRoutes.branchSelection("PREPARATORY", "G06_PRE"))
        assertEquals("textbooks/PHYSICS", AppRoutes.textbooks("PHYSICS"))
        assertEquals("ministerial/MATHEMATICS", AppRoutes.ministerial("MATHEMATICS"))
        assertEquals("السادس الابتدائي", IraqiEduRepository.gradeLabelForCode("G06_PRI"))
        assertEquals("العلمي", IraqiEduRepository.branchLabelForCode("SCIENTIFIC"))
    }
}
