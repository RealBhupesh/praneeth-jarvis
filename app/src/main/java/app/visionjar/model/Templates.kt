package app.visionjar.model

/** Starter routines. They are ordinary, fully editable routines once saved. */
object Templates {
    const val WEEKDAYS = 0b0011111
    const val WEEKEND = 0b1100000
    const val EVERY_DAY = 0b1111111

    data class Template(val name: String, val days: Int, val steps: List<Step>)

    private fun step(name: String, from: String, to: String, category: String, kind: Kind = Kind.Mandatory, reminder: Int? = null) =
        Step(name = name, start = minutes(from), end = minutes(to), kind = kind, category = category, reminder = reminder)

    private fun minutes(time: String) = time.split(":").let { it[0].toInt() * 60 + it[1].toInt() }

    private const val HOME = "Cooking & Household"

    val officeDay = Template("Office Day", WEEKDAYS, listOf(
        step("Wake up", "06:30", "06:45", "Personal", reminder = 0),
        step("Cook breakfast", "06:45", "07:15", HOME),
        step("Prepare lunch", "07:15", "07:40", HOME),
        step("Get ready", "07:40", "08:10", "Personal"),
        step("Commute", "08:15", "09:00", "Work", reminder = 10),
        step("Office", "09:00", "18:00", "Work"),
        step("Return home", "18:00", "18:45", "Work"),
        step("Gym", "19:00", "20:00", "Fitness", reminder = 15),
        step("Cook dinner", "20:15", "21:00", HOME),
        step("Personal time", "21:00", "22:45", "Personal", Kind.Personal),
        step("Sleep", "23:00", "23:30", "Personal", reminder = 15),
    ))

    val workFromHome = Template("Work From Home", WEEKDAYS, listOf(
        step("Wake up", "07:00", "07:15", "Personal", reminder = 0),
        step("Cook breakfast", "07:15", "07:45", HOME),
        step("Deep work", "09:00", "13:00", "Work", reminder = 5),
        step("Cook lunch", "13:00", "13:45", HOME),
        step("Work", "14:00", "18:00", "Work"),
        step("Gym", "18:30", "19:30", "Fitness", reminder = 15),
        step("Cook dinner", "20:00", "20:45", HOME),
        step("Personal time", "21:00", "23:00", "Personal", Kind.Personal),
        step("Sleep", "23:00", "23:30", "Personal", reminder = 15),
    ))

    val weekend = Template("Weekend", WEEKEND, listOf(
        step("Wake up", "08:00", "08:15", "Personal"),
        step("Cook breakfast", "08:30", "09:15", HOME),
        step("Weekly cleaning", "10:00", "11:30", HOME),
        step("Groceries", "11:30", "12:30", HOME),
        step("MY TIME", "14:00", "18:00", "Personal", Kind.Personal),
        step("Cook dinner", "19:30", "20:30", HOME),
        step("Personal time", "21:00", "23:30", "Personal", Kind.Personal),
        step("Sleep", "23:30", "23:59", "Personal", reminder = 15),
    ))

    val restDay = Template("Rest Day", 0b1000000, listOf(
        step("Wake up", "08:30", "08:45", "Personal"),
        step("Cook breakfast", "09:00", "09:45", HOME),
        step("Relax", "10:00", "13:00", "Personal", Kind.Personal),
        step("Cook lunch", "13:00", "14:00", HOME),
        step("Free afternoon", "15:00", "19:00", "Personal", Kind.Personal),
        step("Cook dinner", "19:30", "20:30", HOME),
        step("Sleep", "23:00", "23:30", "Personal", reminder = 15),
    ))

    val custom = Template("Custom Routine", EVERY_DAY, emptyList())

    val all = listOf(officeDay, workFromHome, weekend, restDay, custom)

    fun routine(template: Template, effective: Long, id: String = newId()) = Routine(
        id = id, effective = effective, name = template.name, days = template.days,
        steps = template.steps.map { it.copy(id = newId()) },
    )
}

/** Demonstration data. Every row uses a "sample-" ID so Settings can remove it cleanly. */
object Samples {
    const val PREFIX = "sample-"

    fun present(records: Records) = records.routines.any { it.id.startsWith(PREFIX) } ||
        records.todos.any { it.id.startsWith(PREFIX) } || records.drinks.any { it.id.startsWith(PREFIX) } ||
        records.ideas.any { it.id.startsWith(PREFIX) } || records.leisure.any { it.id.startsWith(PREFIX) }

    private fun id() = PREFIX + newId()

    fun create(today: Long): Records {
        val start = today - 14
        val office = Templates.routine(Templates.officeDay, start, PREFIX + "office").copy(anchor = start)
        val weekend = Templates.routine(Templates.weekend, start, PREFIX + "weekend").copy(anchor = start)
        val routines = listOf(office, weekend)
        val plan = Planner(Records(routines = routines))
        // A believable, imperfect history. Optional MY TIME is never marked.
        val history = (today - 14 until today).flatMap { day ->
            plan.entries(day).filter { it.step.kind == Kind.Mandatory }.mapIndexed { index, entry ->
                val roll = Math.floorMod((day * 31 + index * 17).toInt(), 20)
                entry.copy(status = when {
                    entry.step.name == "Gym" && roll < 6 -> Status.Skipped
                    entry.step.name == "Sleep" && roll < 5 -> Status.Postponed
                    roll == 19 -> Status.Skipped
                    else -> Status.Completed
                })
            }
        }
        val todayDone = plan.entries(today).filter { it.step.kind == Kind.Mandatory }.take(2)
            .map { it.copy(status = Status.Completed) }
        val drinks = (today - 10..today).flatMap { day ->
            val count = if (day == today) 3 else 6 + Math.floorMod(day.toInt(), 5)
            List(count) { Drink(id(), day, if (it % 3 == 0) 500 else 250, 480 + it * 75) }
        }
        val ideas = listOf("Gaming", "Read a book", "Watch a series", "Writing", "Side project", "Meet friends", "Sketching")
            .map { Idea(id(), it) }
        val leisure = listOf(
            Leisure(id(), today - 1, "Gaming", 90), Leisure(id(), today - 2, "Read a book", 45),
            Leisure(id(), today - 3, "Meet friends", 150), Leisure(id(), today - 5, "Side project", 120),
        )
        val todos = listOf(
            Todo(id(), "Prepare sprint demo", "Slides and a short live walkthrough.", "Work", Priority.High, today + 1, 600,
                listOf(Check("Draft slides", true), Check("Record backup video"), Check("Dry run with team")), reminder = 30),
            Todo(id(), "Pay electricity bill", category = "Personal", priority = Priority.High, due = today - 1),
            Todo(id(), "Buy groceries", category = "Cooking & Household", due = today,
                checks = listOf(Check("Rice"), Check("Vegetables"), Check("Eggs"), Check("Coffee"))),
            Todo(id(), "Meal prep for the week", category = "Cooking & Household", due = today - today.date.dayOfWeek.value + 7,
                repeat = Repeat.Weekly),
            Todo(id(), "Renew gym membership", category = "Fitness", due = today + 5),
            Todo(id(), "Portfolio website refresh", "Update projects section.", "Projects", Priority.Low),
            Todo(id(), "Call parents", category = "Personal", due = today - 2, completed = today - 2),
        )
        return Records(routines = routines, entries = history + todayDone, todos = todos, drinks = drinks,
            ideas = ideas, leisure = leisure)
    }
}
