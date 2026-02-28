package com.tararumpum.mobile.planner

enum class PlannerStage(
    val label: String,
    val defaultProgress: Float,
) {
    FindingPlaces("Finding places", 0.2f),
    OptimizingRoute("Optimizing route", 0.45f),
    BuildingDayPlan("Building your day plan", 0.72f),
    FinalizingItinerary("Finalizing itinerary", 0.92f),
}

data class PlannerProgressUpdate(
    val stage: PlannerStage,
    val progress: Float,
    val showCuratingMessage: Boolean,
    val usedOnlineFallback: Boolean = false,
    val message: String = "",
)
