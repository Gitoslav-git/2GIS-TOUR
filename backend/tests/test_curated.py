from datetime import datetime, timezone
from uuid import uuid4

from fastapi.testclient import TestClient

from gulyay.api import app, get_geo_provider, get_route_repository
from gulyay.curated import build_curated_route, load_curated_excursion
from gulyay.models import (CreateCuratedRoute, RouteLeg, StartLocation, StartWalk,
                           WalkPosition)
from gulyay.walk import register_position, start_walk
from gulyay.repository import RouteRepository


class FakeGeo:
    def __init__(self):
        self.calls = []

    def ensure_configured(self):
        pass

    def walking_leg(self, start, end, from_order, to_order):
        self.calls.append((start, end, from_order, to_order))
        return RouteLeg(
            fromOrder=from_order,
            toOrder=to_order,
            distanceMeters=250,
            durationSeconds=180,
            geometry=[[start[1], start[0]], [end[1], end[0]]],
        )


def test_curated_catalog_has_seven_fixed_ordered_stops():
    excursion = load_curated_excursion("drunken-route")

    assert excursion["cityId"] == "nizhny_novgorod"
    assert [stop["name"] for stop in excursion["stops"]] == [
        "Скульптура «Городовой»",
        "Русский пряник",
        "Рок-бар",
        "Cuba Leal",
        "Берлога",
        "Дым Лондон",
        "Коммуналка",
    ]
    assert (excursion["stops"][1]["lat"], excursion["stops"][1]["lon"]) == (
        56.325469, 44.005609,
    )


def test_curated_route_with_gps_routes_to_start_then_all_stops():
    geo = FakeGeo()
    payload = CreateCuratedRoute(
        deviceSessionId="b0d2c030-6447-463d-996e-cb3626a040f3",
        startLocation=StartLocation(lat=56.33, lon=44.01, accuracyMeters=12),
    )

    route = build_curated_route("drunken-route", payload, geo)

    assert route.routeType == "CURATED"
    assert route.curatedExcursionId == "drunken-route"
    assert route.title == "Пьяный маршрут"
    assert len(route.points) == 7
    assert [point.order for point in route.points] == list(range(1, 8))
    assert len(route.legs) == 7
    assert (route.legs[0].fromOrder, route.legs[0].toOrder) == (0, 1)
    assert geo.calls[0][0] == (56.33, 44.01)
    assert geo.calls[0][1] == (56.325846, 44.004659)


def test_curated_route_without_gps_does_not_fake_arrival_at_start():
    geo = FakeGeo()
    route = build_curated_route("drunken-route", CreateCuratedRoute(), geo)

    assert route.startSource == "CURATED_START"
    assert route.approximateStart is True
    assert len(route.legs) == 6
    assert (route.legs[0].fromOrder, route.legs[0].toOrder) == (1, 2)
    assert "GPS" in route.warnings[0]


def test_walk_always_starts_at_first_stop_not_nearest_bar():
    route = build_curated_route("drunken-route", CreateCuratedRoute(), FakeGeo())
    now = datetime.now(timezone.utc)
    state = start_walk(route, StartWalk(routeVersion=route.routeVersion), now)
    later_bar = route.points[5]

    state, progress = register_position(
        state,
        route,
        WalkPosition(
            lat=later_bar.lat,
            lon=later_bar.lon,
            accuracyMeters=10,
            measuredAt=now,
        ),
        now,
    )

    assert state.session.currentPointOrder == 1
    assert state.session.phase == "MOVING"
    assert progress.pointReached is False
    assert progress.distanceMeters > 75


def test_curated_api_bypasses_intent_and_persists_history():
    repository = RouteRepository(":memory:")
    geo = FakeGeo()
    app.dependency_overrides[get_route_repository] = lambda: repository
    app.dependency_overrides[get_geo_provider] = lambda: geo
    session_id = str(uuid4())
    try:
        response = TestClient(app).post(
            "/v1/curated-excursions/drunken-route/routes",
            headers={"X-Device-Session": session_id},
            json={"deviceSessionId": session_id},
        )
        assert response.status_code == 200
        route = response.json()
        assert route["routeType"] == "CURATED"
        assert route["title"] == "Пьяный маршрут"
        assert [point["name"] for point in route["points"]][0] == "Скульптура «Городовой»"
        assert len(route["points"]) == 7

        history = TestClient(app).get(
            "/v1/routes/history", headers={"X-Device-Session": session_id},
        )
        assert history.status_code == 200
        assert history.json()["items"][0]["title"] == "Пьяный маршрут"
    finally:
        app.dependency_overrides.clear()
        repository.close()
