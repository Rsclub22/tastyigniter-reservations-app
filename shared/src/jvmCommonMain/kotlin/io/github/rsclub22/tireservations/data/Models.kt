package io.github.rsclub22.tireservations.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

data class Reservation(
    val id: Long,
    val locationId: Long?,
    val locationName: String?,
    /** Anschrift des Standorts, eine Zeile; nur fuer den Kalendereintrag des Gastes. */
    val locationAddress: String?,
    val guestNum: Int,
    val firstName: String,
    val lastName: String,
    val email: String,
    val telephone: String,
    val comment: String,
    /** Datum und Uhrzeit, wie sie im Restaurant gelten - unabhaengig von der Zone des Geraets. */
    val date: LocalDate?,
    val time: LocalTime?,
    /**
     * Derselbe Beginn als Zeitpunkt (der Server rechnet ihn in UTC um). Nur damit
     * trifft ein Kalendereintrag auch auf einem Geraet in einer anderen Zone die
     * richtige Stunde. Null, wenn der Server das Feld nicht liefert.
     */
    val beginn: Instant?,
    /** Stay time in minutes, `null` means "location default". */
    val duration: Int?,
    val statusId: Long?,
    val statusName: String?,
    val statusColor: String?,
    val tables: List<DiningTable>,
    val tableNames: String?,
    val createdAt: String?,
) {
    val customerName: String get() = "$firstName $lastName".trim()

    /**
     * Mehr Gaeste als Plaetze im Haus: ein Sperrvermerk, keine Gesellschaft - dieselbe
     * Regel wie auf dem Server. Ohne bekannte [hausgroesse] (0) nicht zu entscheiden.
     */
    fun istVermerk(hausgroesse: Int): Boolean = hausgroesse > 0 && guestNum > hausgroesse

    fun toDraft() = ReservationDraft(
        locationId = locationId,
        date = date ?: LocalDate.now(),
        time = time ?: LocalTime.of(18, 0),
        guestNum = guestNum,
        duration = duration,
        firstName = firstName,
        lastName = lastName,
        email = email,
        telephone = telephone,
        comment = comment,
        tableIds = tables.map { it.id },
        statusId = statusId,
    )
}

/** Everything the user can enter when creating or editing a reservation. */
data class ReservationDraft(
    val locationId: Long? = null,
    val date: LocalDate = LocalDate.now(),
    val time: LocalTime = LocalTime.of(18, 0),
    val guestNum: Int = 2,
    val duration: Int? = null,
    val firstName: String = "",
    val lastName: String = "",
    val email: String = "",
    val telephone: String = "",
    val comment: String = "",
    val tableIds: List<Long> = emptyList(),
    val statusId: Long? = null,
)

data class CreateResult(val id: Long, val warning: String? = null)

data class Location(val id: Long, val name: String)

data class DiningTable(
    val id: Long,
    val name: String,
    val minCapacity: Int?,
    val maxCapacity: Int?,
    val enabled: Boolean = true,
)

data class ReservationStatus(val id: Long, val name: String, val color: String?) {
    companion object {
        /** Status records TastyIgniter seeds on a fresh install (used if `/status` is not accessible). */
        val DEFAULTS = listOf(
            ReservationStatus(8, "Pending", "#f0ad4e"),
            ReservationStatus(6, "Confirmed", "#00a65a"),
            ReservationStatus(7, "Canceled", "#dd4b39"),
        )
    }
}

data class ReservationQuery(
    val date: LocalDate? = null,
    val locationId: Long? = null,
    val statusId: Long? = null,
    val search: String? = null,
)

/**
 * Ergebnis einer Listenabfrage. [statusMissing]: mindestens eine Seite musste ohne Status
 * geholt werden, die Eintraege tragen dann keine verlaesslichen Statusangaben.
 */
data class ReservationList(val items: List<Reservation>, val statusMissing: Boolean = false)

/** Eine einzelne Reservierung; [statusMissing] wie bei [ReservationList]. */
data class LoadedReservation(val reservation: Reservation, val statusMissing: Boolean = false)

class ApiException(
    val statusCode: Int,
    override val message: String,
    val fieldErrors: Map<String, List<String>> = emptyMap(),
) : Exception(message) {
    val isUnauthorized: Boolean get() = statusCode == 401
}
