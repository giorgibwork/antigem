package ai.antigem.data.intake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OmegaIntakeTest {
    @Test fun goalPrefersFullText() =
        assertEquals("Check this out", OmegaIntake.buildGoal(null, "  Check this out  ", "n"))

    @Test fun goalJoinsSubjectAndBody() =
        assertEquals("Subject\n\nBody", OmegaIntake.buildGoal("Subject", "Body", "n"))

    @Test fun goalAvoidsDuplicatedSubject() =
        assertEquals("Subject", OmegaIntake.buildGoal("Subject", "Subject", "n"))

    @Test fun goalFallsBackToName() =
        assertEquals("file.md", OmegaIntake.buildGoal(null, null, "file.md"))

    @Test fun goalNeverBlank() =
        assertEquals("Shared item", OmegaIntake.buildGoal(null, "  ", null))

    @Test fun quoteWrapsSimple() =
        assertEquals("'hello world'", OmegaIntake.shellQuote("hello world"))

    @Test fun quoteEscapesSingleQuotes() =
        assertTrue(OmegaIntake.shellQuote("it's").contains("'\\''"))
}
