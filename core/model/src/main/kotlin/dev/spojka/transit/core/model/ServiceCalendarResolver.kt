package dev.spojka.transit.core.model

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Resolves active GTFS service_ids for a calendar date, combining calendar.txt weekday rules,
 * calendar_dates.txt exceptions (added/removed), and midnight-spillover queries (yesterday's
 * trips operating past 24:00:00).
 */
object ServiceCalendarResolver {

    data class EffectiveServiceWindow(
        val todayDate: Int,
        val todayServiceIds: Set<String>,
        val yesterdayDate: Int,
        val yesterdaySpilloverServiceIds: Set<String>,
    )

    /**
     * Returns all service_ids active on [date] according to [calendars] and [exceptions].
     */
    fun resolveActiveServiceIds(
        date: LocalDate,
        calendars: List<ServiceCalendar>,
        exceptions: List<CalendarDateException>,
    ): Set<String> = resolveActiveServiceIds(GtfsDate.toInt(date), calendars, exceptions)

    /**
     * Returns all service_ids active on [yyyymmdd] according to [calendars] and [exceptions].
     */
    fun resolveActiveServiceIds(
        yyyymmdd: Int,
        calendars: List<ServiceCalendar>,
        exceptions: List<CalendarDateException>,
    ): Set<String> {
        val dayOfWeek = GtfsDate.dayOfWeek(yyyymmdd)
        val active = linkedSetOf<String>()

        for (cal in calendars) {
            if (yyyymmdd in cal.startDate..cal.endDate && cal.isActiveOn(dayOfWeek)) {
                active.add(cal.serviceId)
            }
        }

        for (ex in exceptions) {
            if (ex.date == yyyymmdd) {
                when (ex.exceptionType) {
                    CalendarDateException.ADDED -> active.add(ex.serviceId)
                    CalendarDateException.REMOVED -> active.remove(ex.serviceId)
                }
            }
        }

        return active
    }

    /**
     * Resolves both today's active services and yesterday's active services so departure boards
     * and real-time interpolation properly include night lines running past 24:00:00
     * (e.g., 00:15 today may be scheduled as 24:15:00 on yesterday's service_id!).
     */
    fun resolveWithMidnightSpillover(
        date: LocalDate,
        calendars: List<ServiceCalendar>,
        exceptions: List<CalendarDateException>,
    ): EffectiveServiceWindow {
        val todayInt = GtfsDate.toInt(date)
        val yesterdayInt = GtfsDate.toInt(date.minusDays(1))
        return EffectiveServiceWindow(
            todayDate = todayInt,
            todayServiceIds = resolveActiveServiceIds(todayInt, calendars, exceptions),
            yesterdayDate = yesterdayInt,
            yesterdaySpilloverServiceIds = resolveActiveServiceIds(yesterdayInt, calendars, exceptions),
        )
    }

    private fun ServiceCalendar.isActiveOn(dayOfWeek: DayOfWeek): Boolean = when (dayOfWeek) {
        DayOfWeek.MONDAY -> monday
        DayOfWeek.TUESDAY -> tuesday
        DayOfWeek.WEDNESDAY -> wednesday
        DayOfWeek.THURSDAY -> thursday
        DayOfWeek.FRIDAY -> friday
        DayOfWeek.SATURDAY -> saturday
        DayOfWeek.SUNDAY -> sunday
    }
}
