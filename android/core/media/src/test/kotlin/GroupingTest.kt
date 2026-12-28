import io.github.drlight09.adentro.media.groupByMonth
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class GroupingTest {
    @Test
    fun usaElMesDeLaZonaLocalYConservaElOrden() {
        val dates = listOf("2027-01-01T06:00:00Z", "2027-01-01T03:00:00Z", "2026-12-10T12:00:00Z")
            .map { Instant.parse(it).toEpochMilli() }
        val groups = groupByMonth(dates, ZoneId.of("America/Bogota")) { it }
        assertEquals(listOf(YearMonth.of(2027, 1), YearMonth.of(2026, 12)), groups.map { it.first })
        assertEquals(dates.drop(1), groups[1].second)
    }
}
