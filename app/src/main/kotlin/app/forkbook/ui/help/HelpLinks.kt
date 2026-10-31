package app.forkbook.ui.help

import app.forkbook.core.network.FoodApiError
import app.forkbook.ui.nutrition.OnlineProblem

/**
 * Which help entry explains each error the app can show (HELP-2). The `when`s have no `else`, so a new
 * error doesn't compile until it has an entry.
 */
object HelpLinks {

    fun food(error: FoodApiError): HelpEntry = when (error) {
        is FoodApiError.InvalidKey -> HelpEntry.FOOD_USDA_KEY
        is FoodApiError.Offline, is FoodApiError.RateLimited, is FoodApiError.Server, is FoodApiError.BadResponse -> HelpEntry.FOOD_SEARCH_FAILED
    }

    /** A problem the match picker shows. */
    fun online(problem: OnlineProblem): HelpEntry = when (problem) {
        OnlineProblem.INVALID_KEY -> HelpEntry.FOOD_USDA_KEY
        OnlineProblem.OFFLINE, OnlineProblem.RATE_LIMITED, OnlineProblem.SERVER -> HelpEntry.FOOD_SEARCH_FAILED
    }
}
