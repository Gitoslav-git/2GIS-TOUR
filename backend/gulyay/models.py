from __future__ import annotations

from datetime import datetime
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator


class StrictModel(BaseModel):
    model_config = ConfigDict(extra="forbid")


class City(StrictModel):
    cityId: str
    name: str


class StartLocation(StrictModel):
    lat: float = Field(ge=-90, le=90)
    lon: float = Field(ge=-180, le=180)
    accuracyMeters: float = Field(ge=0)


class Filters(StrictModel):
    durationMinutes: int | None = Field(default=None, ge=30, le=720)
    withChildren: bool | None = None
    includeFood: bool | None = None
    unusualPlaces: bool | None = None
    freeOnly: bool | None = None
    maxBudgetRub: int | None = Field(default=None, ge=0, le=1_000_000)
    excludedPlaceTypes: list[str] = Field(default_factory=list, max_length=20)


class CreateRoute(StrictModel):
    cityId: str
    query: str = Field(min_length=3, max_length=1000)
    filters: Filters = Field(default_factory=Filters)
    startLocation: StartLocation | None = None
    deviceSessionId: UUID | None = None
    # Backend-only B2 pilot. Existing Android clients omit it and keep the
    # original point-based route/walk contract.
    routeGroupsEnabled: bool = False

    @field_validator("query")
    @classmethod
    def nonempty_query(cls, value: str) -> str:
        stripped = value.strip()
        if len(stripped) < 3:
            raise ValueError("Введите не менее трёх символов")
        return stripped


class CreateCuratedRoute(StrictModel):
    startLocation: StartLocation | None = None
    deviceSessionId: UUID | None = None


InterestConcept = Literal[
    "ARCHITECTURE", "HISTORIC_PLACES", "LANDMARKS", "MUSEUMS", "PARKS",
    "VIEWPOINTS", "RELIGIOUS_PLACES", "STREET_ART", "UNUSUAL_PLACES",
    "CHILD_FRIENDLY", "CULTURE", "NATURE", "SHOPPING", "ENTERTAINMENT",
    "SCIENCE", "SOVIET", "MILITARY",
]


class DurationIntent(StrictModel):
    mode: Literal["TARGET", "MAXIMUM", "APPROXIMATE", "DEFAULT"]
    targetMinutes: int | None = Field(ge=30, le=720)
    maxMinutes: int | None = Field(ge=30, le=720)
    minMinutes: int | None = Field(ge=30, le=720)


class StartIntent(StrictModel):
    explicitLocationText: str | None = Field(max_length=160)
    isExplicit: bool
    isAmbiguous: bool


class AreaIntent(StrictModel):
    preference: Literal[
        "ANY", "CENTER", "NORTH", "SOUTH", "EAST", "WEST", "DISTRICT",
        "NEAR_LOCATION",
    ]
    locationText: str | None = Field(max_length=120)
    strength: Literal["SOFT", "HARD"]


class MobilityIntent(StrictModel):
    transportMode: Literal["WALKING", "DRIVING"]
    walkingEffort: Literal["VERY_LOW", "LOW", "NORMAL", "HIGH", "NOT_SPECIFIED"]
    compactness: Literal["LOW", "NORMAL", "HIGH"]
    minimizeTotalWalking: bool
    preferredLegMinutes: int | None = Field(ge=1, le=120)
    maxLegMinutes: int | None = Field(ge=1, le=120)
    maxLegDistanceMeters: int | None = Field(ge=50, le=20000)
    maxTotalWalkingMinutes: int | None = Field(ge=1, le=720)
    maxTotalWalkingDistanceMeters: int | None = Field(ge=100, le=50000)


class InterestIntent(StrictModel):
    concept: InterestConcept
    priority: Literal["LOW", "MEDIUM", "HIGH"]
    strength: Literal["SOFT", "HARD"]
    sourceText: str = Field(min_length=1, max_length=120)
    broadeningAllowed: bool


class ExclusionIntent(StrictModel):
    concept: InterestConcept
    strength: Literal["SOFT_NEGATIVE", "HARD_EXCLUSION"]


FoodPreference = Literal[
    "COFFEE", "BREAKFAST", "LUNCH", "DINNER", "DESSERT", "VEGETARIAN",
    "LOCAL_CUISINE", "FAMILY", "FAST_FOOD", "ITALIAN", "JAPANESE",
    "GEORGIAN", "ASIAN", "RUSSIAN", "EUROPEAN", "MEXICAN", "INDIAN",
]


class FoodIntent(StrictModel):
    mode: Literal["NONE", "OPTIONAL", "REQUIRED"]
    timing: Literal["ANY", "START", "MIDDLE", "END", "EXACT_TIME"]
    exactTime: str | None = Field(max_length=5, pattern=r"^\d{2}:\d{2}$")
    preferences: list[FoodPreference] = Field(max_length=6)
    excludedPreferences: list[FoodPreference] = Field(max_length=6)


class RouteStyleIntent(StrictModel):
    pace: Literal["RELAXED", "NORMAL", "INTENSIVE"]
    placeDensity: Literal["LOW", "NORMAL", "HIGH"]
    variety: Literal["LOW", "NORMAL", "HIGH"]
    popularityPreference: Literal[
        "POPULAR", "BALANCED", "NON_TOURISTIC", "NOT_SPECIFIED",
    ]
    requestedPlaceCount: int | None = Field(ge=1, le=8)


class IntentExtraction(StrictModel):
    """Strict LLM output: intent only, never provider facts or API parameters."""

    schemaVersion: Literal["1.0"]
    cityText: str | None = Field(max_length=100)
    duration: DurationIntent
    start: StartIntent
    area: AreaIntent
    directionHint: str | None = Field(max_length=120)
    mobility: MobilityIntent
    interests: list[InterestIntent] = Field(max_length=8)
    exclusions: list[ExclusionIntent] = Field(max_length=8)
    food: FoodIntent
    routeStyle: RouteStyleIntent
    withChildren: bool
    unusualPlaces: bool
    clarificationFields: list[Literal[
        "cityId", "durationMinutes", "startLocationHint", "area",
    ]] = Field(max_length=4)


class QueryPreview(StrictModel):
    cityId: str
    durationMinutes: int
    durationSource: Literal["text", "filter", "default"]
    durationMode: Literal["TARGET", "MAXIMUM", "APPROXIMATE", "DEFAULT"] = "TARGET"
    targetDurationMinutes: int | None = Field(default=None, ge=30, le=720)
    maxDurationMinutes: int | None = Field(default=None, ge=30, le=720)
    minDurationMinutes: int | None = Field(default=None, ge=30, le=720)
    interests: list[str]
    interestPriorities: dict[str, Literal["LOW", "MEDIUM", "HIGH"]] = Field(
        default_factory=dict,
    )
    hardInterests: list[str] = Field(default_factory=list)
    hardExclusions: list[str] = Field(default_factory=list)
    softExclusions: list[str] = Field(default_factory=list)
    includeFood: bool
    foodMode: Literal["NONE", "OPTIONAL", "REQUIRED"] = "NONE"
    foodTiming: Literal["ANY", "START", "MIDDLE", "END", "EXACT_TIME"] = "ANY"
    foodExactTime: str | None = Field(default=None, max_length=5, pattern=r"^\d{2}:\d{2}$")
    foodPreferences: list[str] = Field(default_factory=list)
    excludedFoodPreferences: list[str] = Field(default_factory=list)
    withChildren: bool
    unusualPlaces: bool
    freeOnly: bool = False
    maxBudgetRub: int | None = Field(default=None, ge=0, le=1_000_000)
    excludedPlaceTypes: list[str] = Field(default_factory=list, max_length=20)
    centerOnly: bool
    areaStrength: Literal["SOFT", "HARD"] = "SOFT"
    locationHint: str | None = Field(default=None, max_length=120)
    startLocationHint: str | None = Field(default=None, max_length=160)
    directionHint: str | None = Field(default=None, max_length=120)
    preferShortWalks: bool = False
    walkingEffort: Literal[
        "VERY_LOW", "LOW", "NORMAL", "HIGH", "NOT_SPECIFIED",
    ] = "NOT_SPECIFIED"
    compactness: Literal["LOW", "NORMAL", "HIGH"] = "NORMAL"
    minimizeTotalWalking: bool = False
    preferredWalkingMinutes: int | None = Field(default=None, ge=1, le=120)
    maxWalkingMinutes: int | None = Field(default=None, ge=1, le=120)
    maxWalkingDistanceMeters: int | None = Field(default=None, ge=50, le=20000)
    maxTotalWalkingMinutes: int | None = Field(default=None, ge=1, le=720)
    maxTotalWalkingDistanceMeters: int | None = Field(default=None, ge=100, le=50000)
    routePace: Literal["RELAXED", "NORMAL", "INTENSIVE"] = "NORMAL"
    placeDensity: Literal["LOW", "NORMAL", "HIGH"] = "NORMAL"
    variety: Literal["LOW", "NORMAL", "HIGH"] = "NORMAL"
    popularityPreference: Literal[
        "POPULAR", "BALANCED", "NON_TOURISTIC", "NOT_SPECIFIED",
    ] = "NOT_SPECIFIED"
    requestedPlaceCount: int | None = Field(default=None, ge=1, le=8)
    allowSinglePlace: bool = False
    specificTerms: list[str] = Field(default_factory=list, max_length=12)
    warnings: list[str]


class SearchArea(StrictModel):
    label: str
    lat: float = Field(ge=-90, le=90)
    lon: float = Field(ge=-180, le=180)
    radiusMeters: int = Field(ge=500, le=20000)
    source: Literal["city", "direction", "2gis", "geo"]


class PlaceCandidate(StrictModel):
    placeId: str
    name: str
    lat: float
    lon: float
    rubrics: list[str]
    schedule: dict
    isFood: bool
    providerType: str = ""
    matchedConcepts: list[str] = Field(default_factory=list)
    matchedFoodPreferences: list[str] = Field(default_factory=list)
    catalogId: str | None = None
    catalogLevel: Literal["AREA", "COMPLEX", "POI"] | None = None
    catalogParentId: str | None = None
    catalogRelation: Literal["CONTAINS", "CLUSTER_MEMBER"] | None = None
    catalogType: str | None = None
    catalogTags: list[str] = Field(default_factory=list)
    catalogAccessCost: Literal["FREE", "PAID", "MIXED"] | None = None
    catalogPriceFromRub: int | None = Field(default=None, ge=0)
    catalogPriceToRub: int | None = Field(default=None, ge=0)
    catalogVisitMin: int | None = Field(default=None, ge=1)
    catalogVisitMax: int | None = Field(default=None, ge=1)
    catalogRelaxationLevel: int | None = Field(default=None, ge=0, le=3)
    catalogSemanticScore: float | None = Field(default=None, ge=0, le=1)
    catalogFinalScore: float | None = Field(default=None, ge=0, le=1)
    catalogLexicalScore: float | None = Field(default=None, ge=0, le=1)


class PlaceSummary(StrictModel):
    placeId: str
    name: str
    lat: float
    lon: float
    isFood: bool


class RoutePoint(StrictModel):
    order: int
    placeId: str
    name: str
    lat: float
    lon: float
    visitMinutes: int
    scheduleStatus: Literal["OPEN", "CLOSED", "UNKNOWN"]
    isFood: bool
    # Stable persisted provenance. Array indexes change when a recommendation is
    # inserted, so recommendation eligibility must not be inferred from order.
    pointType: Literal["TOUR", "COFFEE", "RESTAURANT", "FOOD", "OTHER"] = "TOUR"
    catalogId: str | None = None

    @model_validator(mode="before")
    @classmethod
    def migrate_legacy_point_type(cls, value):
        if isinstance(value, dict) and "pointType" not in value:
            value = dict(value)
            value["pointType"] = "FOOD" if value.get("isFood") else "TOUR"
        return value


class RouteLeg(StrictModel):
    fromOrder: int
    toOrder: int
    distanceMeters: int
    durationSeconds: int
    geometry: list[tuple[float, float]]

    @field_validator("geometry")
    @classmethod
    def bound_geometry_for_mobile_map(
            cls, points: list[tuple[float, float]]) -> list[tuple[float, float]]:
        """Also compacts routes restored from databases created by older releases."""
        max_points = 120
        if len(points) <= max_points:
            return points
        last_index = len(points) - 1
        sampled: list[tuple[float, float]] = []
        for position in range(max_points):
            point = points[round(position * last_index / (max_points - 1))]
            if not sampled or sampled[-1] != point:
                sampled.append(point)
        return sampled


class RouteZoneGeometry(StrictModel):
    type: Literal["Polygon", "MultiPolygon"]
    coordinates: list


class RouteWaypoint(StrictModel):
    order: int = Field(ge=1)
    catalogId: str
    placeId: str
    name: str
    lat: float = Field(ge=-90, le=90)
    lon: float = Field(ge=-180, le=180)
    relation: Literal["CONTAINS", "CLUSTER_MEMBER"]


class RouteWaypointLeg(StrictModel):
    fromWaypointOrder: int = Field(ge=0)
    toWaypointOrder: int = Field(ge=1)
    distanceMeters: int = Field(ge=0)
    durationSeconds: int = Field(ge=0)
    geometry: list[tuple[float, float]]


class RouteChild(StrictModel):
    catalogId: str
    placeId: str | None = None
    name: str
    lat: float | None = Field(default=None, ge=-90, le=90)
    lon: float | None = Field(default=None, ge=-180, le=180)
    relation: Literal["CONTAINS", "CLUSTER_MEMBER"]

    @model_validator(mode="after")
    def validate_coordinates(self) -> "RouteChild":
        if (self.lat is None) != (self.lon is None):
            raise ValueError("route child coordinates must be both present or both absent")
        return self


class RouteGroup(StrictModel):
    pointOrder: int = Field(ge=1, le=8)
    catalogId: str
    children: list[RouteChild] = Field(default_factory=list)
    # Legacy B2 fields remain readable for stored routes created before free-roam groups.
    waypoints: list[RouteWaypoint] = Field(default_factory=list)
    waypointLegs: list[RouteWaypointLeg] = Field(default_factory=list)
    visitZone: RouteZoneGeometry | None = None

    @model_validator(mode="after")
    def validate_waypoint_path(self) -> "RouteGroup":
        if not self.children and not self.waypoints:
            raise ValueError("route group must contain catalog children")
        if not self.waypoints:
            if self.waypointLegs:
                raise ValueError("walking legs require legacy waypoints")
            return self
        expected = list(range(1, len(self.waypoints) + 1))
        if [item.order for item in self.waypoints] != expected:
            raise ValueError("route group waypoint orders must be contiguous")
        if len(self.waypointLegs) != len(self.waypoints):
            raise ValueError("every route group waypoint needs a walking leg")
        for index, leg in enumerate(self.waypointLegs):
            if (leg.fromWaypointOrder, leg.toWaypointOrder) != (index, index + 1):
                raise ValueError("route group walking legs must be contiguous")
        return self


class Route(StrictModel):
    routeId: UUID
    routeVersion: int
    status: Literal["READY", "ACTIVE", "COMPLETED", "STOPPED"]
    routeType: Literal["GENERATED", "CURATED"] = "GENERATED"
    curatedExcursionId: str | None = None
    title: str | None = None
    cityId: str
    query: str
    filters: Filters
    searchArea: SearchArea
    approximateStart: bool
    startLat: float | None = Field(default=None, ge=-90, le=90)
    startLon: float | None = Field(default=None, ge=-180, le=180)
    startSource: Literal[
        "USER_GEO", "TEXT_ANCHOR", "CITY_NO_GEO_OVERRIDE", "CITY_CENTER",
        "CURATED_START", "LEGACY",
    ] = "LEGACY"
    maxWalkingMinutes: int | None = Field(default=None, ge=1, le=120)
    planningStatus: Literal["SUCCESS", "DEGRADED"] = "SUCCESS"
    durationUtilization: float = Field(default=1.0, ge=0)
    planningScore: float = Field(default=0.0, ge=0, le=100)
    planningAttempts: int = Field(default=1, ge=1)
    unmetPreferences: list[str] = Field(default_factory=list)
    requestedMinutes: int
    # Persist duration provenance: EDIT_POINTS must never turn an internal
    # default into a user-facing restriction after a restart.
    durationSource: Literal["text", "filter", "default"] = "default"
    durationMode: Literal["TARGET", "MAXIMUM", "APPROXIMATE", "DEFAULT"] = "DEFAULT"
    maxDurationMinutes: int | None = Field(default=None, ge=30, le=720)
    durationOverrunAccepted: bool = False
    routePace: Literal["RELAXED", "NORMAL", "INTENSIVE"] = "NORMAL"
    totalMinutes: int
    unusedMinutes: int
    points: list[RoutePoint]
    legs: list[RouteLeg]
    warnings: list[str]
    routeGroupsEnabled: bool = False
    routeGroups: list[RouteGroup] = Field(default_factory=list)


class GuestHistoryItem(StrictModel):
    routeId: UUID
    routeVersion: int
    cityId: str
    title: str
    totalMinutes: int
    pointCount: int
    updatedAt: str
    walkStatus: Literal["ACTIVE", "PAUSED", "COMPLETED", "STOPPED"] | None = None


class RouteRevision(StrictModel):
    baseVersion: int = Field(ge=1)
    mode: Literal["CHANGE_QUERY", "EDIT_POINTS", "CHAT_REVISION"]
    query: str | None = Field(default=None, min_length=3, max_length=1000)
    message: str | None = Field(default=None, min_length=2, max_length=1000)
    previousReply: str | None = Field(default=None, max_length=1500)
    filters: Filters | None = None
    pointIds: list[str] | None = Field(default=None, min_length=1, max_length=8)
    allowDurationOverrun: bool = False

    @field_validator("query")
    @classmethod
    def nonempty_revision_query(cls, value: str | None) -> str | None:
        if value is None:
            return None
        stripped = value.strip()
        if len(stripped) < 3:
            raise ValueError("Введите не менее трёх символов")
        return stripped

    @field_validator("pointIds")
    @classmethod
    def unique_point_ids(cls, values: list[str] | None) -> list[str] | None:
        if values is None:
            return None
        cleaned = [value.strip() for value in values]
        if any(not value or len(value) > 200 or "," in value for value in cleaned):
            raise ValueError("Некорректный идентификатор точки")
        if len(set(cleaned)) != len(cleaned):
            raise ValueError("Точки маршрута не должны повторяться")
        return cleaned


class StartWalk(StrictModel):
    routeVersion: int = Field(ge=1)


class WalkPosition(StrictModel):
    lat: float = Field(ge=-90, le=90)
    lon: float = Field(ge=-180, le=180)
    accuracyMeters: float = Field(ge=0)
    measuredAt: datetime

    @field_validator("measuredAt")
    @classmethod
    def timezone_required(cls, value: datetime) -> datetime:
        if value.tzinfo is None or value.utcoffset() is None:
            raise ValueError("measuredAt must include timezone")
        return value


class WalkAction(StrictModel):
    action: Literal["PAUSE", "RESUME", "STOP"]


class Visit(StrictModel):
    pointOrder: int = Field(ge=1, le=8)
    reachedAt: datetime
    leftAt: datetime | None = None
    durationSeconds: int | None = Field(default=None, ge=0)
    catalogId: str | None = None


class WalkSession(StrictModel):
    walkId: UUID
    routeId: UUID
    routeVersion: int = Field(ge=1)
    status: Literal["ACTIVE", "PAUSED", "COMPLETED", "STOPPED"]
    currentPointOrder: int | None = Field(default=None, ge=1, le=8)
    startedAt: datetime
    endedAt: datetime | None = None
    estimatedRemainingMinutes: int = Field(ge=0)
    visits: list[Visit] = Field(default_factory=list)
    phase: Literal["MOVING", "VISITING"] = "MOVING"
    visitStartedAt: datetime | None = None
    visitElapsedSeconds: int = Field(default=0, ge=0)
    # Kept only so walk JSON written by releases <= 0.7.4 remains readable.
    finalPointVisitStartedAt: datetime | None = None


class WalkProgress(StrictModel):
    walk: WalkSession
    pointReached: bool
    pointExited: bool = False
    exitConfirmationPending: bool = False
    exitThresholdMeters: int = Field(default=95, ge=1)
    distanceMeters: int | None = Field(default=None, ge=0)


class PartnerOfferAction(StrictModel):
    type: Literal["ADD_TO_ROUTE"]
    label: str = Field(min_length=1, max_length=80)


class PartnerOffer(StrictModel):
    offerId: str = Field(min_length=1, max_length=120)
    partnerBrandId: str = Field(min_length=1, max_length=80)
    dgisPlaceId: str = Field(min_length=1, max_length=120)
    title: str = Field(min_length=1, max_length=160)
    description: str = Field(min_length=1, max_length=1000)
    venueName: str = Field(min_length=1, max_length=240)
    walkingMinutes: int = Field(ge=1, le=120)
    category: Literal["COFFEE", "RESTAURANT"]
    # Preview suggestions are never commercial offers.
    isCommercial: bool = True
    action: PartnerOfferAction


class RecommendationDecision(StrictModel):
    pointPlaceId: str = Field(min_length=1, max_length=200)
    decision: Literal["ACCEPTED", "DISMISSED"]
    category: Literal["COFFEE", "RESTAURANT"] | None = None
    partnerBrandId: str | None = Field(default=None, max_length=80)
    dgisPlaceId: str | None = Field(default=None, max_length=120)
    decidedAt: datetime


class RecommendationSelection(StrictModel):
    pointPlaceId: str = Field(min_length=1, max_length=200)
    selectedAt: datetime
    originLat: float = Field(ge=-90, le=90)
    originLon: float = Field(ge=-180, le=180)
    offer: PartnerOffer


class WalkRecommendationState(StrictModel):
    usedCategories: list[Literal["COFFEE", "RESTAURANT"]] = Field(default_factory=list)
    decisions: list[RecommendationDecision] = Field(default_factory=list)
    exhaustedPointPlaceIds: list[str] = Field(default_factory=list)
    selected: RecommendationSelection | None = None

    @field_validator("usedCategories")
    @classmethod
    def unique_categories(cls, values: list[str]) -> list[str]:
        return list(dict.fromkeys(values))


class WalkState(StrictModel):
    session: WalkSession
    lastMeasuredAt: datetime | None = None
    # Optional so walk JSON persisted by older releases remains readable.
    # Partner discovery reuses this accepted device position and never starts GPS.
    lastPosition: WalkPosition | None = None
    proximityStartedAt: datetime | None = None
    proximityPointOrder: int | None = Field(default=None, ge=1, le=8)
    exitStartedAt: datetime | None = None
    exitPointOrder: int | None = Field(default=None, ge=1, le=8)
    # Exit requires an initial detection plus three fresh confirmations.
    # Defaults keep persisted walks from earlier releases readable and restart
    # an in-flight legacy exit sequence conservatively.
    exitLastConfirmedAt: datetime | None = None
    exitConfirmationCount: int = Field(default=0, ge=0, le=4)
    exitDirectNextPointOrder: int | None = Field(default=None, ge=1, le=8)
    pausedAt: datetime | None = None
    pausedSeconds: int = Field(default=0, ge=0)
    visitPausedSeconds: int = Field(default=0, ge=0)
    # Legacy equivalent of visitPausedSeconds for final-point-only timers.
    finalPointPausedSeconds: int = Field(default=0, ge=0)
    # Stored in walk_json, so limits and point decisions survive both app and
    # backend restarts without introducing a second state store.
    recommendations: WalkRecommendationState = Field(default_factory=WalkRecommendationState)


class PartnerOfferResponse(StrictModel):
    status: Literal["AVAILABLE", "NONE", "PROVIDER_UNAVAILABLE"]
    offer: PartnerOffer | None = None


class InsertSuggestedPlaceRequest(StrictModel):
    expectedRouteVersion: int = Field(ge=1)
    partnerBrandId: str = Field(min_length=1, max_length=80)
    dgisPlaceId: str = Field(min_length=1, max_length=120)


class InsertSuggestedPlaceResponse(StrictModel):
    route: Route
    walk: WalkSession
