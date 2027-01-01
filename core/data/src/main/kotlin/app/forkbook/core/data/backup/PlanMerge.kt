package app.forkbook.core.data.backup

import app.forkbook.core.data.db.BackupDao
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** The meal plan in a backup (schema 5). */
internal object PlanMerge {

    /**
     * Joins the file's plan to this phone's. A meal this phone already has something for stays as it is; one that's in
     * both is the later edit. A cook none of whose meals come in stays out, unless it's a batch with no meals of its own.
     */
    suspend fun merge(dao: BackupDao, export: ForkbookExport) {
        val slots = dao.mealSlots().associateBy { it.kind }
        dao.upsertMealSlots(export.mealSlots.filter { row -> slots[row.kind]?.let { it.updatedAt < row.updatedAt } ?: true })
        val fixed = dao.fixedMeals().associateBy { it.id }
        dao.upsertFixedMeals(export.fixedMeals.filter { row -> fixed[row.id]?.let { it.updatedAt < row.updatedAt } ?: true })

        val entries = dao.planEntries().associateBy { it.id }
        val cooks = dao.planCooks().associateBy { it.id }
        val taken = entries.values.map { it.date to it.meal }.toSet()
        val incoming = export.planEntries.filter { row -> entries[row.id]?.let { it.updatedAt < row.updatedAt } ?: ((row.date to row.meal) !in taken) }
        val eaten = export.planEntries.mapNotNull { it.cookId }.toSet()
        val wanted = incoming.mapNotNull { it.cookId }.toSet()
        dao.upsertPlanCooks(export.planCooks.filter { row -> cooks[row.id]?.let { it.updatedAt < row.updatedAt } ?: (row.id in wanted || row.id !in eaten) })
        dao.upsertPlanEntries(incoming)
    }

    /** Every meal's cook is in the file, and every day is one; else the file was changed. */
    fun consistent(export: ForkbookExport): Boolean {
        val cooks = export.planCooks.map { it.id }.toSet()
        return export.planEntries.all { (it.cookId == null || it.cookId in cooks) && isDay(it.date) } && export.planCooks.all { isDay(it.date) }
    }

    private fun isDay(text: String): Boolean = try {
        LocalDate.parse(text)
        true
    } catch (_: DateTimeParseException) {
        false
    }
}
