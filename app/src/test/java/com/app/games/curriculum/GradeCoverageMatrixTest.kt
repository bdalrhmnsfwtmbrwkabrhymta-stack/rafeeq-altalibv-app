package com.app.games.curriculum

import com.app.games.HighSchoolCurriculumBank
import com.app.games.HighSchoolGrade
import com.app.games.HighSchoolSubject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * مصفوفة تغطية البنك لكل صف × مادة.
 *
 * مش بتفترض إن كل صف عنده أسئلة (ده محتوى لسه بيتجهز)، بس بتطبع المصفوفة كاملة
 * عشان أي حد يشوف بالظبط أنهي صف/مادة عنده كام سؤال، وبتتأكد من الثوابت اللي
 * لو اتكسرت اللعبة تبقى غلط: ٣ خيارات، خيارات مختلفة، correctIndex صح،
 * ومفيش سؤال من صف تاني بيتقدّم لصف مختلف.
 */
class GradeCoverageMatrixTest {

    @Test
    fun coverageMatrixIsReportedAndInvariantsHold() {
        val rows = mutableListOf<String>()
        var gradesWithAnyContent = 0

        HighSchoolGrade.values().forEach { grade ->
            var perGrade = 0
            HighSchoolSubject.values().forEach { subject ->
                val count = HighSchoolCurriculumBank.countFor(grade, subject)
                if (count > 0) {
                    val deck = HighSchoolCurriculumBank.getOfflineQuestions(grade, subject, "matrix")
                    deck.forEach { q ->
                        assertEquals("خيارات مش 3: ${q.prompt}", 3, q.options.size)
                        assertEquals(
                            "خيارات مكررة: ${q.prompt}",
                            3,
                            q.options.map { it.trim() }.toSet().size
                        )
                        assertTrue("correctIndex برة النطاق: ${q.prompt}", q.correctIndex in 0..2)
                        assertTrue(
                            "سؤال من صف تاني في ديك $grade: ${q.prompt}",
                            q.grade == null || q.grade == grade
                        )
                    }
                    perGrade += count
                    rows += "${grade.name}\t${subject.name}\t$count"
                }
            }
            if (perGrade > 0) gradesWithAnyContent++
        }

        println("=== GRADE COVERAGE MATRIX ===")
        println("grades=${HighSchoolGrade.values().size} subjects=${HighSchoolSubject.values().size}")
        println("gradesWithContent=$gradesWithAnyContent")
        println("grade\tsubject\tcount")
        rows.forEach { println(it) }
        println("=== END MATRIX ===")

        assertTrue("مفيش أي صف عنده أسئلة في البنك", gradesWithAnyContent > 0)
    }
}
