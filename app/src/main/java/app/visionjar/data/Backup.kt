package app.visionjar.data

import app.visionjar.model.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val json = Json { encodeDefaults = true }

@Serializable
data class Backup(val version: Int, val records: Records, val settings: Settings) {
    fun encode(): String = json.encodeToString(this)

    companion object {
        const val VERSION = 1
        fun decode(text: String): Backup = json.decodeFromString<Backup>(text).apply { validate() }
    }

    private fun validate() {
        require(version == VERSION)
        fun day(value: Long) = require(value in 0..47846) // 1970–2100
        fun name(value: String) = require(value.isNotBlank() && value.length <= 512)
        fun validStep(s: Step) {
            name(s.name)
            name(s.id)
            if (s.start == null) require(s.end == null && s.reminder == null)
            else require(s.start in 0..1439 && s.end != null && s.end in 0..1439 && s.end != s.start)
            s.reminder?.let { require(it in 0..1440) }
        }
        with(records) {
            require(routines.distinctBy { it.id to it.effective }.size == routines.size)
            routines.forEach {
                name(it.id)
                name(it.name)
                day(it.effective)
                day(it.anchor)
                require(it.days in 1..127 && it.interval in 1..52 && it.steps.isNotEmpty())
                require(it.steps.distinctBy(Step::id).size == it.steps.size)
                it.steps.forEach { step -> validStep(step); require(step.start != null) }
            }
            exceptions.forEach { day(it.day) }
            entries.forEach { name(it.id); day(it.day); validStep(it.step) }
            todos.forEach {
                name(it.title)
                name(it.id)
                require(it.minutes in 5..720)
                it.due?.let(::day)
                it.completed?.let(::day)
                if (it.due == null) require(it.repeat == Repeat.None && it.time == null && it.reminder == null)
                it.time?.let { t -> require(t in 0..1439) }
                it.reminder?.let { m -> require(m in 0..1440) }
                it.checks.forEach { check -> name(check.label) }
            }
            drinks.forEach { day(it.day); require(it.ml in 1..10000 && it.minute in 0..1439) }
            goals.forEach { day(it.day); require(it.ml in 1..20000) }
            ideas.forEach { name(it.title) }
            leisure.forEach { day(it.day); name(it.title); require(it.minutes in 1..1440) }
        }
        require(settings.waterHours in 0..12)
        name(settings.title)
        settings.customCategories.forEach(::name)
    }
}
