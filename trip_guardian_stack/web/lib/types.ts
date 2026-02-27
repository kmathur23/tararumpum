export type TravelMode = "car" | "train" | "flight" | "mixed";

export interface IntermediateCity {
  name: string;
  stay_days: number;
}

export interface EnergyProfile {
  walking_tolerance: number;
  heat_sensitivity: number;
  crowd_tolerance: number;
  rest_preference: number;
}

export interface Preferences {
  interests: string[];
  pace: string;
  energy_profile: EnergyProfile;
}

export interface Constraints {
  max_walking_km_per_day: number;
  day_start_time: string;
  day_end_time: string;
  accessibility_required: boolean;
  avoid_tolls: boolean;
  avoid_highways: boolean;
}

export interface TripCreateRequest {
  user_email: string;
  user_name: string;
  origin: string;
  destination: string;
  start_date: string;
  end_date: string;
  travel_mode: TravelMode;
  preferences: Preferences;
  constraints: Constraints;
  intermediate_cities: IntermediateCity[];
}

export interface DayStop {
  order: number;
  name: string;
  city: string;
  category: string;
  start_time: string;
  end_time: string;
  note?: string;
  provider_id?: string;
}

export interface TravelLeg {
  from_city: string;
  to_city: string;
  mode: string;
  distance_km: number;
  duration_min: number;
  buffer_min: number;
  polyline?: string;
}

export interface DayPlan {
  day_index: number;
  date: string;
  city: string;
  summary: string;
  stops: DayStop[];
  travel_legs: TravelLeg[];
}

export interface EssentialItem {
  category: string;
  name: string;
  city: string;
  distance_from_route_km: number;
  phone?: string;
  metadata: Record<string, unknown>;
}

export interface LegEssentials {
  leg_index: number;
  from_city: string;
  to_city: string;
  items: EssentialItem[];
}

export interface GroundingFact {
  fact_id: string;
  text: string;
  city?: string;
  source?: string;
  score: number;
}

export interface GroundingPack {
  route_facts: GroundingFact[];
  stop_facts: Record<string, GroundingFact[]>;
}

export interface RejectedOption {
  option_name: string;
  reason: string;
}

export interface DecisionReason {
  decision_id: string;
  target_name: string;
  target_type: string;
  reason: string;
  matched_preferences: string[];
  rejected_options: RejectedOption[];
  source_refs: string[];
}

export interface ItineraryPlan {
  trip_id?: string;
  version_id?: string;
  version_number: number;
  days_requested: number;
  days_recommended: number;
  route_cities: string[];
  day_plans: DayPlan[];
  essentials_along_route: LegEssentials[];
  grounding: GroundingPack;
  decision_log: DecisionReason[];
  narration: string;
  confidence: number;
}

export interface TripCreateResponse {
  trip_id: string;
  user_id: string;
  plan: ItineraryPlan;
}

export interface TripReadResponse {
  trip_id: string;
  user_id: string;
  origin: string;
  destination: string;
  start_date: string;
  end_date: string;
  travel_mode: TravelMode;
  preferences: Preferences;
  constraints: Constraints;
  intermediate_cities: IntermediateCity[];
  plan: ItineraryPlan;
}

export interface ReplanResponse {
  old_version: number;
  new_version: number;
  explanation: string;
  why_changed: string[];
  confidence: number;
  monitor_event?: GuardianEvent;
  diff: {
    shifted_stop_count: number;
    dropped_stop_count: number;
    dropped_stops: string[];
  };
  plan: ItineraryPlan;
}

export interface GuardianEvent {
  event_type: string;
  threshold_minutes: number;
  observed_eta_drift_minutes: number;
  weather_risk_level?: string;
  closed_poi_count: number;
  should_replan: boolean;
  explanation: string;
}

export interface FeedbackResponse {
  feedback_id: string;
  tokens_awarded: number;
  new_balance: number;
}

export interface TokenBalance {
  user_id: string;
  balance: number;
  premium_until: string | null;
}

export interface RedeemResponse {
  success: boolean;
  balance: number;
  premium_until: string | null;
  message: string;
}
