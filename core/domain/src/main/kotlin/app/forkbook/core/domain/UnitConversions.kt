package app.forkbook.core.domain

/** Exact conversion factors. Storage is always kcal, ml, g, mg. */
object UnitConversions {
    const val KJ_PER_KCAL = 4.184
    const val ML_PER_FL_OZ = 29.5735295625
    const val G_PER_OZ = 28.349523125

    fun kcalToKj(kcal: Double) = kcal * KJ_PER_KCAL
    fun kjToKcal(kj: Double) = kj / KJ_PER_KCAL
    fun flOzToMl(oz: Double) = oz * ML_PER_FL_OZ
    fun mlToFlOz(ml: Double) = ml / ML_PER_FL_OZ
    fun ozToG(oz: Double) = oz * G_PER_OZ
    fun gToOz(g: Double) = g / G_PER_OZ
}
