package app.forkbook.core.domain.timer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TimerParserTest {

    private fun minutes(text: String): List<Double> = TimerParser.find(text).map { it.lowMs / 60_000.0 }

    private fun covered(text: String): List<String> = TimerParser.find(text).map { text.substring(it.range) }

    @Test fun minutesInEveryUsualSpelling() {
        for (text in listOf("Bake 25 minutes", "Bake 25 minute", "Bake 25 min", "Bake 25 mins", "Bake 25min", "Bake for 25 minutes.")) {
            assertThat(minutes(text)).containsExactly(25.0)
        }
    }

    @Test fun hoursAndCompoundTimes() {
        assertThat(minutes("Roast 1 hour")).containsExactly(60.0)
        assertThat(minutes("Roast 2 hrs")).containsExactly(120.0)
        assertThat(minutes("Roast 1 hr 15 min")).containsExactly(75.0)
        assertThat(minutes("Roast 1 hour and 15 minutes")).containsExactly(75.0)
        assertThat(minutes("Roast 1 hour, 15 minutes")).containsExactly(75.0)
        assertThat(minutes("Roast 2h")).containsExactly(120.0)
        assertThat(minutes("Roast 1h 30min")).containsExactly(90.0)
    }

    @Test fun theWholeDurationIsTheSpan() {
        assertThat(covered("Roast 1 hr 15 min, then rest")).containsExactly("1 hr 15 min")
        assertThat(covered("Bake 25–30 minutes.")).containsExactly("25–30 minutes")
    }

    @Test fun fractionsOfAnHour() {
        assertThat(minutes("Braise 1½ hours")).containsExactly(90.0)
        assertThat(minutes("Braise 1 1/2 hours")).containsExactly(90.0)
        assertThat(minutes("Braise 1.5 hours")).containsExactly(90.0)
        assertThat(minutes("Braise 1,5 horas")).containsExactly(90.0)
        assertThat(minutes("Braise ½ hour")).containsExactly(30.0)
        assertThat(minutes("Braise two and a half hours")).containsExactly(150.0)
    }

    @Test fun rangesStartAtTheLowEnd() {
        val span = TimerParser.find("Bake 25–30 minutes").single()
        assertThat(span.lowMs).isEqualTo(25 * 60_000L)
        assertThat(span.highMs).isEqualTo(30 * 60_000L)
        assertThat(TimerParser.find("Bake 25-30 min").single().highMs).isEqualTo(30 * 60_000L)
        assertThat(TimerParser.find("Bake 25 to 30 minutes").single().highMs).isEqualTo(30 * 60_000L)
        assertThat(TimerParser.find("Bake 2 or 3 minutes").single().highMs).isEqualTo(3 * 60_000L)
    }

    @Test fun aRangeCanCrossUnits() {
        val span = TimerParser.find("Simmer 45 minutes to 1 hour").single()
        assertThat(span.lowMs).isEqualTo(45 * 60_000L)
        assertThat(span.highMs).isEqualTo(60 * 60_000L)
    }

    @Test fun wordsForNumbersAndHalves() {
        assertThat(minutes("Rest five minutes")).containsExactly(5.0)
        assertThat(minutes("Rest an hour")).containsExactly(60.0)
        assertThat(minutes("Rest a minute")).containsExactly(1.0)
        assertThat(minutes("Rest half an hour")).containsExactly(30.0)
        assertThat(minutes("Rest a quarter of an hour")).containsExactly(15.0)
        assertThat(minutes("Rest forty-five minutes")).containsExactly(45.0)
    }

    @Test fun seconds() {
        assertThat(minutes("Whisk 30 seconds")).containsExactly(0.5)
        assertThat(minutes("Whisk 45 sec")).containsExactly(0.75)
    }

    @Test fun portuguese() {
        assertThat(minutes("Asse por 25 minutos")).containsExactly(25.0)
        assertThat(minutes("Asse por 1 hora")).containsExactly(60.0)
        assertThat(minutes("Asse por 1 hora e 15 minutos")).containsExactly(75.0)
        assertThat(minutes("Asse por uma hora e meia")).containsExactly(90.0)
        assertThat(minutes("Asse por 2 horas e meia")).containsExactly(150.0)
        assertThat(minutes("Asse por meia hora")).containsExactly(30.0)
        assertThat(minutes("Asse por 1h30")).containsExactly(90.0)
        assertThat(minutes("Asse por 1h30min")).containsExactly(90.0)
        assertThat(minutes("Asse por cinco minutos")).containsExactly(5.0)
        assertThat(minutes("Bata por 30 segundos")).containsExactly(0.5)
        assertThat(TimerParser.find("Asse por 25 a 30 minutos").single().highMs).isEqualTo(30 * 60_000L)
    }

    @Test fun aHyphenatedDuration() {
        assertThat(minutes("Give it a 10-minute rest")).containsExactly(10.0)
    }

    @Test fun severalDurationsInOneStep() {
        assertThat(minutes("Bake 25 minutes, then rest 10 minutes")).containsExactly(25.0, 10.0).inOrder()
    }

    @Test fun vagueTimesAreNotTimers() {
        val texts = listOf(
            "Chill overnight", "Bake until golden", "Cook a few minutes", "Cook several minutes", "Add a second egg",
            "Use a second bowl", "Stir every 5 minutes", "Stir a cada 5 minutos", "Add 2 cups flour", "Heat to 350°F",
            "Use a 12-inch pan", "Add 1/2 tsp salt", "Serve in 4 bowls",
        )
        for (text in texts) assertThat(TimerParser.find(text)).isEmpty()
    }

    @Test fun zeroIsNotATimer() {
        assertThat(TimerParser.find("Cook 0 minutes")).isEmpty()
    }

    @Test fun namedAfterTheAction() {
        fun name(text: String) = TimerParser.find(text).single().name
        assertThat(name("Bake for 25 minutes.")).isEqualTo("Bake")
        assertThat(name("Bake at 350°F for 25 minutes.")).isEqualTo("Bake")
        assertThat(name("Reduce the heat and simmer for 20 minutes.")).isEqualTo("Simmer")
        assertThat(name("Simmer, covered, for 20 minutes.")).isEqualTo("Simmer")
        assertThat(name("Season well. Let the dough rest for 1 hour.")).isEqualTo("Rest")
        assertThat(name("Leave to cool for 10 minutes.")).isEqualTo("Cool")
        assertThat(name("Deixe descansar por 10 minutos.")).isEqualTo("Descansar")
        assertThat(name("Asse por 25 minutos.")).isEqualTo("Asse")
    }

    @Test fun eachDurationInAStepGetsItsOwnName() {
        val spans = TimerParser.find("Bake at 350°F for 25 minutes, then cool for 10 minutes.")
        assertThat(spans.map { it.name }).containsExactly("Bake", "Cool").inOrder()
    }

    @Test fun noNameWhenTheTextSaysNone() {
        assertThat(TimerParser.find("After 10 minutes, flip.").single().name).isNull()
        assertThat(TimerParser.find("25 minutes in the oven.").single().name).isNull()
    }
}
