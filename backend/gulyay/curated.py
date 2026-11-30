from __future__ import annotations

import json
import math
from pathlib import Path
from uuid import uuid4

from .geo import GeoProvider, GeoRouteNotFound
from .models import (CreateCuratedRoute, Filters, Route, RoutePoint,
                     SearchArea)


class CuratedExcursionNotFound(Exception):
    pass


class CuratedExcursionInvalid(Exception):
    pass


def bundled_curated_excursions_path() -> Path:
    return Path(__file__).resolve().parent.parent / "data" / "curated_excursions.json"


def load_curated_excursion(excursion_id: str, path: Path | None = None) -> dict:
    source = path or bundled_curated_excursions_path()
    try:
        payload = json.loads(source.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise CuratedExcursionInvalid() from exc
    for item in payload.get("excursions", []):
        if item.get("excursionId") == excursion_id:
            _validate_excursion(item)
            return item
    raise CuratedExcursionNotFound()


def build_curated_route(excursion_id: str, payload: CreateCuratedRoute,
                        geo: GeoProvider) -> Route:
    definition = load_curated_excursion(excursion_id)
    raw_stops = definition["stops"]
    route_points = [RoutePoint(
        order=index + 1,
        placeId=stop["placeId"],
        name=stop["name"],
        lat=float(stop["lat"]),
        lon=float(stop["lon"]),
        visitMinutes=0,
        scheduleStatus="UNKNOWN",
        isFood=False,
        pointType="TOUR",
    ) for index, stop in enumerate(raw_stops)]

    has_user_start = payload.startLocation is not None
    current = ((payload.startLocation.lat, payload.startLocation.lon)
               if payload.startLocation else (route_points[0].lat, route_points[0].lon))
    legs = []
    for index, point in enumerate(route_points):
        if index == 0 and not has_user_start:
            continue
        try:
            legs.append(geo.walking_leg(
                current, (point.lat, point.lon), index, index + 1,
            ))
        except GeoRouteNotFound:
            raise
        current = point.lat, point.lon

    walking_seconds = sum(leg.durationSeconds for leg in legs)
    total_minutes = max(1, math.ceil(walking_seconds / 60))
    first = route_points[0]
    return Route(
        routeId=uuid4(), routeVersion=1, status="READY",
        routeType="CURATED", curatedExcursionId=excursion_id,
        title=definition["title"], cityId=definition["cityId"],
        query=definition["title"], filters=Filters(),
        searchArea=SearchArea(
            label="Готовая экскурсия",
            lat=first.lat, lon=first.lon, radiusMeters=12000, source="city",
        ),
        approximateStart=not has_user_start,
        startLat=(payload.startLocation.lat if payload.startLocation else first.lat),
        startLon=(payload.startLocation.lon if payload.startLocation else first.lon),
        startSource="USER_GEO" if has_user_start else "CURATED_START",
        planningStatus="SUCCESS", durationUtilization=1.0,
        planningScore=100.0, planningAttempts=1, unmetPreferences=[],
        requestedMinutes=total_minutes, durationSource="default",
        durationMode="DEFAULT", routePace="NORMAL",
        totalMinutes=total_minutes, unusedMinutes=0,
        points=route_points, legs=legs,
        warnings=([] if has_user_start else [
            "Геопозиция не передана: старт не будет засчитан без GPS-подтверждения"
        ]),
        routeGroupsEnabled=False, routeGroups=[],
    )


def _validate_excursion(item: dict) -> None:
    if (not isinstance(item.get("title"), str)
            or item.get("cityId") != "nizhny_novgorod"):
        raise CuratedExcursionInvalid()
    stops = item.get("stops")
    if not isinstance(stops, list) or not 1 <= len(stops) <= 8:
        raise CuratedExcursionInvalid()
    identifiers = []
    for stop in stops:
        if not isinstance(stop, dict):
            raise CuratedExcursionInvalid()
        identifier = stop.get("placeId")
        lat, lon = stop.get("lat"), stop.get("lon")
        if (not isinstance(identifier, str) or not identifier
                or not isinstance(stop.get("name"), str)
                or not isinstance(lat, (int, float)) or not -90 <= lat <= 90
                or not isinstance(lon, (int, float)) or not -180 <= lon <= 180):
            raise CuratedExcursionInvalid()
        identifiers.append(identifier)
    if len(set(identifiers)) != len(identifiers):
        raise CuratedExcursionInvalid()
