package ir.moshtaghi.shiftcalendar

import java.util.concurrent.TimeUnit
import java.util.Locale
import com.ibm.icu.util.PersianCalendar
import java.util.Calendar

/**
 * One shared schedule model for fixed, rotating, and mixed teams.
 *
 * A member assigned to one stage is fixed automatically.
 * A member assigned to two or more stages follows that ordered rotation.
 * No separate "fixed/rotating" switch is required.
 */
data class ShiftMemberPlan(
    val memberName: String,
    val sequence: List<String>
) {
    init {
        require(memberName.isNotBlank())
        require(sequence.isNotEmpty())
        require(sequence.none { it.isBlank() })
    }

    val isFixed: Boolean get() = sequence.size == 1
}

data class ShiftStageDefinition(
    val name: String,
    val durationDays: Int
) {
    init {
        require(name.isNotBlank())
        require(durationDays > 0)
    }
}

object UnifiedShiftPlan {
    /**
     * Compact, version-tolerant preference format:
     * member~stage>stage;member~stage
     * Reserved separators are stripped from names when encoding.
     */
    fun encodeMembers(members: List<ShiftMemberPlan>): String =
        members.joinToString(";") { member ->
            clean(member.memberName) + "~" +
                member.sequence.joinToString(">") { clean(it) }
        }

    fun decodeMembers(raw: String?): List<ShiftMemberPlan> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(";").mapNotNull { item ->
            val parts = item.split("~", limit = 2)
            if (parts.size != 2 || parts[0].isBlank()) return@mapNotNull null
            val sequence = parts[1].split(">").map { it.trim() }.filter { it.isNotEmpty() }
            if (sequence.isEmpty()) null else runCatching {
                ShiftMemberPlan(parts[0].trim(), sequence)
            }.getOrNull()
        }
    }

    fun encodeStages(stages: List<ShiftStageDefinition>): String =
        stages.joinToString(";") { clean(it.name) + "," + it.durationDays }

    fun decodeStages(raw: String?): List<ShiftStageDefinition> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(";").mapNotNull { item ->
            val parts = item.split(",", limit = 2)
            if (parts.size != 2) return@mapNotNull null
            val days = parts[1].toIntOrNull() ?: return@mapNotNull null
            runCatching { ShiftStageDefinition(parts[0].trim(), days) }.getOrNull()
        }
    }

    /**
     * Resolves the member's stage on a Persian-calendar date.
     * One assigned stage means fixed; multiple stages rotate automatically.
     * Durations come from the shared stage definitions, with one day as a safe
     * fallback if a member references a stage not present in the definitions.
     */
    fun stageForDate(
        member: ShiftMemberPlan,
        definitions: List<ShiftStageDefinition>,
        anchorYear: Int,
        anchorMonthZeroBased: Int,
        anchorDay: Int,
        year: Int,
        monthZeroBased: Int,
        day: Int
    ): String {
        if (member.sequence.size == 1) return member.sequence.first()
        val durations = member.sequence.map { name ->
            definitions.firstOrNull { it.name == name }?.durationDays ?: 1
        }
        val cycleLength = durations.sum().coerceAtLeast(1)
        val locale = Locale("fa", "IR")
        fun dateMillis(y: Int, m: Int, d: Int): Long =
            PersianCalendar(locale).apply {
                clear()
                set(Calendar.YEAR, y)
                set(Calendar.MONTH, m)
                set(Calendar.DAY_OF_MONTH, d)
                set(Calendar.HOUR_OF_DAY, 12)
            }.timeInMillis

        val difference = TimeUnit.MILLISECONDS.toDays(
            dateMillis(year, monthZeroBased, day) -
                dateMillis(anchorYear, anchorMonthZeroBased, anchorDay)
        ).toInt()
        var position = ((difference % cycleLength) + cycleLength) % cycleLength
        member.sequence.forEachIndexed { index, stageName ->
            if (position < durations[index]) return stageName
            position -= durations[index]
        }
        return member.sequence.last()
    }

    private fun clean(value: String): String =
        value.trim().replace("~", "").replace(">", "").replace(";", "").replace(",", "")
}
