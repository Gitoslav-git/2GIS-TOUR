package ru.gulyay.app;

import android.os.SystemClock;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;

final class ApiClient {
    private static final int MAX_RESPONSE_BYTES = 2_000_000;
    private ApiClient() { }

    static final class PlaceOption {
        final String placeId;
        final String catalogId;
        final String name;
        final boolean food;
        final double lat;
        final double lon;

        PlaceOption(String placeId, String name, boolean food) {
            this(placeId, name, food, Double.NaN, Double.NaN);
        }

        PlaceOption(String placeId, String name, boolean food, double lat, double lon) {
            this(placeId, null, name, food, lat, lon);
        }

        PlaceOption(String placeId, String catalogId, String name, boolean food,
                    double lat, double lon) {
            this.placeId = placeId;
            this.catalogId = catalogId;
            this.name = name;
            this.food = food;
            this.lat = lat;
            this.lon = lon;
        }

        @Override public String toString() {
            return food ? name + " (еда)" : name;
        }
    }

    static final class RouteWaypoint {
        final int order;
        final String catalogId, placeId, name, relation;
        final double lat, lon;

        RouteWaypoint(int order, String catalogId, String placeId, String name,
                      double lat, double lon, String relation) {
            this.order = order; this.catalogId = catalogId; this.placeId = placeId;
            this.name = name; this.lat = lat; this.lon = lon; this.relation = relation;
        }
    }

    static final class RouteWaypointLeg {
        final int fromWaypointOrder, toWaypointOrder, distanceMeters, durationSeconds;
        final List<GeoCoordinate> path;

        RouteWaypointLeg(int fromWaypointOrder, int toWaypointOrder, int distanceMeters,
                         int durationSeconds, List<GeoCoordinate> path) {
            this.fromWaypointOrder = fromWaypointOrder;
            this.toWaypointOrder = toWaypointOrder;
            this.distanceMeters = Math.max(0, distanceMeters);
            this.durationSeconds = Math.max(0, durationSeconds);
            this.path = path;
        }
    }

    static final class RouteChild {
        final String catalogId, placeId, name, relation;
        final double lat, lon;

        RouteChild(String catalogId, String placeId, String name,
                   double lat, double lon, String relation) {
            this.catalogId = catalogId; this.placeId = placeId; this.name = name;
            this.lat = lat; this.lon = lon; this.relation = relation;
        }

        boolean hasCoordinates() { return Double.isFinite(lat) && Double.isFinite(lon); }
    }

    static final class RouteGroup {
        final int pointOrder;
        final String catalogId;
        final List<RouteChild> children;
        final List<RouteWaypoint> waypoints;
        final List<RouteWaypointLeg> waypointLegs;
        final boolean hasVisitZone;

        RouteGroup(int pointOrder, String catalogId, List<RouteWaypoint> waypoints,
                   List<RouteWaypointLeg> waypointLegs) {
            this(pointOrder, catalogId, childrenFromLegacy(waypoints), waypoints,
                    waypointLegs, true);
        }

        RouteGroup(int pointOrder, String catalogId, List<RouteChild> children,
                   List<RouteWaypoint> waypoints, List<RouteWaypointLeg> waypointLegs,
                   boolean hasVisitZone) {
            this.pointOrder = pointOrder; this.catalogId = catalogId;
            this.children = children;
            this.waypoints = waypoints; this.waypointLegs = waypointLegs;
            this.hasVisitZone = hasVisitZone;
        }

        private static List<RouteChild> childrenFromLegacy(List<RouteWaypoint> waypoints) {
            List<RouteChild> children = new ArrayList<>();
            if (waypoints != null) for (RouteWaypoint waypoint : waypoints) {
                children.add(new RouteChild(waypoint.catalogId, waypoint.placeId,
                        waypoint.name, waypoint.lat, waypoint.lon, waypoint.relation));
            }
            return children;
        }
    }

    static final class GeoCoordinate {
        final double lat;
        final double lon;

        GeoCoordinate(double lat, double lon) {
            this.lat = lat;
            this.lon = lon;
        }
    }

    static final class RouteLegGeometry {
        final int toOrder;
        final int distanceMeters;
        final int durationSeconds;
        final List<GeoCoordinate> path;

        RouteLegGeometry(int toOrder, List<GeoCoordinate> path) {
            this(toOrder, 0, 0, path);
        }

        RouteLegGeometry(int toOrder, int distanceMeters, int durationSeconds,
                         List<GeoCoordinate> path) {
            this.toOrder = toOrder;
            this.distanceMeters = Math.max(0, distanceMeters);
            this.durationSeconds = Math.max(0, durationSeconds);
            this.path = path;
        }
    }

    static final class Result {
        final boolean success;
        final String message;
        final String routeId;
        final int routeVersion;
        final int retryAfterSeconds;
        final String errorCode;
        final List<PlaceOption> points;
        final List<GeoCoordinate> path;
        List<RouteLegGeometry> legGeometries;
        boolean routeGroupsEnabled;
        List<RouteGroup> routeGroups;
        boolean transientFailure;
        boolean conversationReply;
        int totalMinutes;
        int requestedMinutes;
        int projectedMinutes;
        int overrunMinutes;
        String durationMode;
        int totalDistanceMeters;
        double startLat;
        double startLon;
        String startSource;
        String routeType;
        String curatedExcursionId;
        String title;

        Result(boolean success, String message, String routeId, int routeVersion) {
            this(success, message, routeId, routeVersion, 0, null,
                    Collections.emptyList());
        }

        Result(boolean success, String message, String routeId, int routeVersion,
               int retryAfterSeconds, String errorCode) {
            this(success, message, routeId, routeVersion, retryAfterSeconds, errorCode,
                    Collections.emptyList());
        }

        Result(boolean success, String message, String routeId, int routeVersion,
               int retryAfterSeconds, String errorCode, List<PlaceOption> points) {
            this(success, message, routeId, routeVersion, retryAfterSeconds, errorCode,
                    points, Collections.emptyList());
        }

        Result(boolean success, String message, String routeId, int routeVersion,
               int retryAfterSeconds, String errorCode, List<PlaceOption> points,
               List<GeoCoordinate> path) {
            this.success = success;
            this.message = message;
            this.routeId = routeId;
            this.routeVersion = routeVersion;
            this.retryAfterSeconds = retryAfterSeconds;
            this.errorCode = errorCode;
            this.points = points;
            this.path = path;
            this.legGeometries = Collections.emptyList();
            this.routeGroupsEnabled = false;
            this.routeGroups = Collections.emptyList();
            this.transientFailure = false;
            this.totalMinutes = -1;
            this.requestedMinutes = -1;
            this.projectedMinutes = -1;
            this.overrunMinutes = -1;
            this.durationMode = "";
            this.totalDistanceMeters = -1;
            this.startLat = Double.NaN;
            this.startLon = Double.NaN;
            this.startSource = "LEGACY";
            this.routeType = "GENERATED";
            this.curatedExcursionId = null;
            this.title = null;
        }

        boolean isCurated() { return "CURATED".equals(routeType); }
    }

    static final class SearchResult {
        final boolean success;
        final String message;
        final int retryAfterSeconds;
        final List<PlaceOption> items;

        SearchResult(boolean success, String message, int retryAfterSeconds,
                     List<PlaceOption> items) {
            this.success = success;
            this.message = message;
            this.retryAfterSeconds = retryAfterSeconds;
            this.items = items;
        }
    }

    static final class GuestHistoryItem {
        final String routeId, cityId, title, updatedAt, walkStatus;
        final int routeVersion, totalMinutes, pointCount;
        GuestHistoryItem(String routeId, int routeVersion, String cityId, String title,
                         int totalMinutes, int pointCount, String updatedAt, String walkStatus) {
            this.routeId = routeId; this.routeVersion = routeVersion; this.cityId = cityId;
            this.title = title; this.totalMinutes = totalMinutes; this.pointCount = pointCount;
            this.updatedAt = updatedAt; this.walkStatus = walkStatus;
        }

        boolean finished() {
            return "COMPLETED".equals(walkStatus) || "STOPPED".equals(walkStatus);
        }
    }

    static String routeSnapshot(Result route) {
        if (route == null || !route.success) return null;
        try {
            long savedAtElapsedMillis = elapsedRealtimeForSnapshot();
            JSONObject json = new JSONObject();
            json.put("routeId", route.routeId).put("routeVersion", route.routeVersion)
                    .put("message", route.message).put("totalMinutes", route.totalMinutes)
                    .put("requestedMinutes", route.requestedMinutes)
                    .put("totalDistanceMeters", route.totalDistanceMeters)
                    .put("startSource", route.startSource)
                    .put("routeType", route.routeType)
                    .put("curatedExcursionId", route.curatedExcursionId)
                    .put("title", route.title)
                    .put("offlineSnapshotSavedAtElapsedMs", savedAtElapsedMillis)
                    .put("offlineSnapshotExpiresAtElapsedMs",
                            savedAtElapsedMillis + RouteSnapshotPolicy.OFFLINE_VIEW_WINDOW_MILLIS);
            if (Double.isFinite(route.startLat) && Double.isFinite(route.startLon)) {
                json.put("startLat", route.startLat).put("startLon", route.startLon);
            }
            JSONArray points = new JSONArray();
            for (PlaceOption point : route.points) points.put(new JSONObject()
                    .put("id", point.placeId).put("catalogId", point.catalogId)
                    .put("name", point.name).put("food", point.food)
                    .put("lat", point.lat).put("lon", point.lon));
            JSONArray path = new JSONArray();
            for (GeoCoordinate point : route.path) path.put(new JSONArray()
                    .put(point.lat).put(point.lon));
            json.put("points", points).put("path", path)
                    .put("routeGroupsEnabled", route.routeGroupsEnabled)
                    .put("legGeometries", routeLegsJson(route.legGeometries))
                    .put("routeGroups", routeGroupsJson(route.routeGroups));
            return json.toString();
        } catch (Exception ignored) { return null; }
    }

    private static long elapsedRealtimeForSnapshot() {
        try { return SystemClock.elapsedRealtime(); }
        catch (RuntimeException unavailableInJvmTests) { return 1L; }
    }

    static Result routeFromSnapshot(String raw) {
        try {
            JSONObject json = new JSONObject(raw);
            JSONArray sourcePoints = json.getJSONArray("points");
            List<PlaceOption> points = new ArrayList<>();
            for (int i = 0; i < sourcePoints.length(); i++) {
                JSONObject item = sourcePoints.getJSONObject(i);
                points.add(new PlaceOption(item.getString("id"), item.optString("catalogId", null),
                        item.getString("name"),
                        item.optBoolean("food"), item.getDouble("lat"), item.getDouble("lon")));
            }
            List<GeoCoordinate> path = new ArrayList<>();
            JSONArray sourcePath = json.optJSONArray("path");
            if (sourcePath != null) for (int i = 0; i < sourcePath.length(); i++) {
                JSONArray item = sourcePath.getJSONArray(i);
                path.add(new GeoCoordinate(item.getDouble(0), item.getDouble(1)));
            }
            Result result = new Result(true, json.optString("message", "Сохранённый маршрут"),
                    json.getString("routeId"), json.getInt("routeVersion"), 0, null, points, path);
            result.totalMinutes = json.optInt("totalMinutes", -1);
            result.requestedMinutes = json.optInt("requestedMinutes", result.totalMinutes);
            result.totalDistanceMeters = json.optInt("totalDistanceMeters", -1);
            result.startLat = json.optDouble("startLat", Double.NaN);
            result.startLon = json.optDouble("startLon", Double.NaN);
            result.startSource = json.optString("startSource", "LEGACY");
            result.routeType = json.optString("routeType", "GENERATED");
            result.curatedExcursionId = json.optString("curatedExcursionId", null);
            result.title = json.optString("title", null);
            result.routeGroupsEnabled = json.optBoolean("routeGroupsEnabled", false);
            result.legGeometries = snapshotRouteLegs(json.optJSONArray("legGeometries"));
            result.routeGroups = parseRouteGroups(json.optJSONArray("routeGroups"), true);
            if (result.routeGroupsEnabled && json.optJSONArray("routeGroups") == null) return null;
            return result;
        } catch (Exception ignored) { return null; }
    }

    private static JSONArray coordinatesJson(List<GeoCoordinate> path) throws Exception {
        JSONArray value = new JSONArray();
        for (GeoCoordinate point : path) value.put(new JSONArray().put(point.lat).put(point.lon));
        return value;
    }

    private static List<GeoCoordinate> snapshotCoordinates(JSONArray value) throws Exception {
        List<GeoCoordinate> path = new ArrayList<>();
        if (value == null) return path;
        for (int i = 0; i < value.length(); i++) {
            JSONArray point = value.getJSONArray(i);
            path.add(new GeoCoordinate(point.getDouble(0), point.getDouble(1)));
        }
        return path;
    }

    private static JSONArray routeLegsJson(List<RouteLegGeometry> legs) throws Exception {
        JSONArray value = new JSONArray();
        if (legs == null) return value;
        for (RouteLegGeometry leg : legs) value.put(new JSONObject()
                .put("toOrder", leg.toOrder).put("distanceMeters", leg.distanceMeters)
                .put("durationSeconds", leg.durationSeconds)
                .put("path", coordinatesJson(leg.path)));
        return value;
    }

    private static List<RouteLegGeometry> snapshotRouteLegs(JSONArray value) throws Exception {
        List<RouteLegGeometry> legs = new ArrayList<>();
        if (value == null) return legs;
        for (int i = 0; i < value.length(); i++) {
            JSONObject leg = value.getJSONObject(i);
            legs.add(new RouteLegGeometry(leg.getInt("toOrder"),
                    leg.optInt("distanceMeters"), leg.optInt("durationSeconds"),
                    snapshotCoordinates(leg.optJSONArray("path"))));
        }
        return legs;
    }

    private static JSONArray routeGroupsJson(List<RouteGroup> groups) throws Exception {
        JSONArray value = new JSONArray();
        if (groups == null) return value;
        for (RouteGroup group : groups) {
            JSONArray children = new JSONArray();
            for (RouteChild child : group.children) {
                JSONObject item = new JSONObject()
                        .put("catalogId", child.catalogId).put("placeId", child.placeId)
                        .put("name", child.name).put("relation", child.relation);
                item.put("lat", child.hasCoordinates() ? child.lat : JSONObject.NULL);
                item.put("lon", child.hasCoordinates() ? child.lon : JSONObject.NULL);
                children.put(item);
            }
            JSONArray waypoints = new JSONArray();
            for (RouteWaypoint waypoint : group.waypoints) waypoints.put(new JSONObject()
                    .put("order", waypoint.order).put("catalogId", waypoint.catalogId)
                    .put("placeId", waypoint.placeId).put("name", waypoint.name)
                    .put("lat", waypoint.lat).put("lon", waypoint.lon)
                    .put("relation", waypoint.relation));
            JSONArray legs = new JSONArray();
            for (RouteWaypointLeg leg : group.waypointLegs) legs.put(new JSONObject()
                    .put("fromWaypointOrder", leg.fromWaypointOrder)
                    .put("toWaypointOrder", leg.toWaypointOrder)
                    .put("distanceMeters", leg.distanceMeters)
                    .put("durationSeconds", leg.durationSeconds)
                    .put("path", coordinatesJson(leg.path)));
            value.put(new JSONObject().put("pointOrder", group.pointOrder)
                    .put("catalogId", group.catalogId).put("children", children)
                    .put("waypoints", waypoints).put("waypointLegs", legs)
                    .put("hasVisitZone", group.hasVisitZone));
        }
        return value;
    }

    private static List<RouteGroup> parseRouteGroups(JSONArray groups, boolean snapshot)
            throws Exception {
        List<RouteGroup> parsed = new ArrayList<>();
        if (groups == null) return parsed;
        for (int i = 0; i < groups.length(); i++) {
            JSONObject group = groups.getJSONObject(i);
            List<RouteChild> children = new ArrayList<>();
            JSONArray sourceChildren = group.optJSONArray("children");
            if (sourceChildren != null) for (int j = 0; j < sourceChildren.length(); j++) {
                JSONObject child = sourceChildren.getJSONObject(j);
                children.add(new RouteChild(child.getString("catalogId"),
                        child.optString("placeId", null), child.getString("name"),
                        child.optDouble("lat", Double.NaN),
                        child.optDouble("lon", Double.NaN),
                        child.optString("relation", "")));
            }
            List<RouteWaypoint> waypoints = new ArrayList<>();
            JSONArray sourceWaypoints = group.optJSONArray("waypoints");
            if (sourceWaypoints != null) for (int j = 0; j < sourceWaypoints.length(); j++) {
                JSONObject waypoint = sourceWaypoints.getJSONObject(j);
                waypoints.add(new RouteWaypoint(waypoint.getInt("order"),
                        waypoint.optString("catalogId", null),
                        waypoint.optString("placeId", null), waypoint.getString("name"),
                        waypoint.getDouble("lat"), waypoint.getDouble("lon"),
                        waypoint.optString("relation", "")));
            }
            List<RouteWaypointLeg> legs = new ArrayList<>();
            JSONArray sourceLegs = group.optJSONArray("waypointLegs");
            if (sourceLegs != null) for (int j = 0; j < sourceLegs.length(); j++) {
                JSONObject leg = sourceLegs.getJSONObject(j);
                List<GeoCoordinate> path;
                if (snapshot) {
                    path = snapshotCoordinates(leg.optJSONArray("path"));
                } else {
                    path = backendCoordinates(leg.optJSONArray("geometry"));
                }
                legs.add(new RouteWaypointLeg(leg.getInt("fromWaypointOrder"),
                        leg.getInt("toWaypointOrder"), leg.optInt("distanceMeters"),
                        leg.optInt("durationSeconds"), compactPath(path, 240)));
            }
            // A legacy route normalized by a newer backend may contain children: []
            // alongside the original waypoints, so an empty list must also fall back.
            if (children.isEmpty()) for (RouteWaypoint waypoint : waypoints) {
                children.add(new RouteChild(waypoint.catalogId, waypoint.placeId,
                        waypoint.name, waypoint.lat, waypoint.lon, waypoint.relation));
            }
            boolean hasVisitZone = snapshot
                    ? group.optBoolean("hasVisitZone", true)
                    : group.has("visitZone") && !group.isNull("visitZone");
            parsed.add(new RouteGroup(group.getInt("pointOrder"),
                    group.optString("catalogId", null), children, waypoints, legs,
                    hasVisitZone));
        }
        return parsed;
    }

    private static List<GeoCoordinate> backendCoordinates(JSONArray value) throws Exception {
        List<GeoCoordinate> path = new ArrayList<>();
        if (value == null) return path;
        for (int i = 0; i < value.length(); i++) {
            JSONArray coordinate = value.getJSONArray(i);
            GeoCoordinate next = new GeoCoordinate(coordinate.getDouble(1), coordinate.getDouble(0));
            if (path.isEmpty() || path.get(path.size() - 1).lat != next.lat
                    || path.get(path.size() - 1).lon != next.lon) path.add(next);
        }
        return path;
    }

    static boolean isSnapshotValidForOfflineView(String raw, String expectedRouteId,
                                                  int expectedVersion, long nowElapsedMillis) {
        try {
            JSONObject json = new JSONObject(raw);
            return RouteSnapshotPolicy.isValidForOfflineView(
                    json.getString("routeId"), json.getInt("routeVersion"),
                    json.optLong("offlineSnapshotSavedAtElapsedMs", -1L),
                    json.optLong("offlineSnapshotExpiresAtElapsedMs", -1L),
                    expectedRouteId, expectedVersion, nowElapsedMillis);
        } catch (Exception ignored) {
            return false;
        }
    }

    static final class WalkResult {
        final boolean success;
        final String message;
        final String walkId;
        final String status;
        final int currentPointOrder;
        final int remainingMinutes;
        final boolean pointReached;
        final int distanceMeters;
        final String errorCode;
        final int retryAfterSeconds;
        final String phase;
        final int visitElapsedSeconds;
        final boolean pointExited;
        final boolean exitConfirmationPending;
        final int exitThresholdMeters;
        boolean transientFailure;

        WalkResult(boolean success, String message, String walkId, String status,
                   int currentPointOrder, int remainingMinutes, boolean pointReached,
                   int distanceMeters, String errorCode) {
            this(success, message, walkId, status, currentPointOrder, remainingMinutes,
                    pointReached, distanceMeters, errorCode, 0,
                    "MOVING", 0, false);
        }

        WalkResult(boolean success, String message, String walkId, String status,
                   int currentPointOrder, int remainingMinutes, boolean pointReached,
                   int distanceMeters, String errorCode, int retryAfterSeconds) {
            this(success, message, walkId, status, currentPointOrder, remainingMinutes,
                    pointReached, distanceMeters, errorCode, retryAfterSeconds,
                    "MOVING", 0, false, false, 95);
        }

        WalkResult(boolean success, String message, String walkId, String status,
                   int currentPointOrder, int remainingMinutes, boolean pointReached,
                   int distanceMeters, String errorCode, int retryAfterSeconds,
                   String phase, int visitElapsedSeconds,
                   boolean pointExited) {
            this(success, message, walkId, status, currentPointOrder, remainingMinutes,
                    pointReached, distanceMeters, errorCode, retryAfterSeconds, phase,
                    visitElapsedSeconds, pointExited, false, 95);
        }

        WalkResult(boolean success, String message, String walkId, String status,
                   int currentPointOrder, int remainingMinutes, boolean pointReached,
                   int distanceMeters, String errorCode, int retryAfterSeconds,
                   String phase, int visitElapsedSeconds,
                   boolean pointExited, boolean exitConfirmationPending) {
            this(success, message, walkId, status, currentPointOrder, remainingMinutes,
                    pointReached, distanceMeters, errorCode, retryAfterSeconds, phase,
                    visitElapsedSeconds, pointExited, exitConfirmationPending, 95);
        }

        WalkResult(boolean success, String message, String walkId, String status,
                   int currentPointOrder, int remainingMinutes, boolean pointReached,
                   int distanceMeters, String errorCode, int retryAfterSeconds,
                   String phase, int visitElapsedSeconds,
                   boolean pointExited, boolean exitConfirmationPending,
                   int exitThresholdMeters) {
            this.success = success;
            this.message = message;
            this.walkId = walkId;
            this.status = status;
            this.currentPointOrder = currentPointOrder;
            this.remainingMinutes = remainingMinutes;
            this.pointReached = pointReached;
            this.distanceMeters = distanceMeters;
            this.errorCode = errorCode;
            this.retryAfterSeconds = retryAfterSeconds;
            this.phase = phase;
            this.visitElapsedSeconds = visitElapsedSeconds;
            this.pointExited = pointExited;
            this.exitConfirmationPending = exitConfirmationPending;
            this.exitThresholdMeters = Math.max(1, exitThresholdMeters);
            this.transientFailure = false;
        }
    }

    static Result createRoute(String cityId, String query, String sessionId) throws Exception {
        return createRoute(cityId, query, sessionId, null, null);
    }

    static Result createRoute(String cityId, String query, String sessionId,
                              Double startLat, Double startLon) throws Exception {
        return createRoute(cityId, query, sessionId, startLat, startLon, 100.0);
    }

    static Result createRoute(String cityId, String query, String sessionId,
                              Double startLat, Double startLon,
                              Double accuracyMeters) throws Exception {
        return createRoute(cityId, query, sessionId, startLat, startLon, accuracyMeters,
                new JSONObject());
    }

    static Result createRoute(String cityId, String query, String sessionId,
                              Double startLat, Double startLon, Double accuracyMeters,
                              JSONObject filters) throws Exception {
        JSONObject payload = createRoutePayload(cityId, query, sessionId,
                startLat, startLon, accuracyMeters, filters, BuildConfig.ROUTE_GROUPS_ENABLED);
        Log.i(BackendConfig.LOG_TAG, createRouteLogSummary(payload));
        return send("/v1/routes", payload, sessionId, cityId);
    }

    static Result createCuratedRoute(String excursionId, String sessionId,
                                     Double startLat, Double startLon,
                                     Double accuracyMeters) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("deviceSessionId", sessionId);
        if (startLat != null && startLon != null) {
            JSONObject location = new JSONObject();
            location.put("lat", startLat);
            location.put("lon", startLon);
            location.put("accuracyMeters", accuracyMeters == null
                    ? 100.0 : Math.max(0.0, accuracyMeters));
            payload.put("startLocation", location);
        }
        return send("/v1/curated-excursions/" + excursionId + "/routes", payload,
                sessionId, "nizhny_novgorod");
    }

    static JSONObject createRoutePayload(String cityId, String query, String sessionId,
                                         Double startLat, Double startLon,
                                         Double accuracyMeters, JSONObject filters)
            throws Exception {
        return createRoutePayload(cityId, query, sessionId, startLat, startLon,
                accuracyMeters, filters, BuildConfig.ROUTE_GROUPS_ENABLED);
    }

    static JSONObject createRoutePayload(String cityId, String query, String sessionId,
                                         Double startLat, Double startLon,
                                         Double accuracyMeters, JSONObject filters,
                                         boolean routeGroupsEnabled) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("cityId", cityId);
        payload.put("query", query);
        payload.put("deviceSessionId", sessionId);
        payload.put("filters", filters == null ? new JSONObject() : filters);
        if (routeGroupsEnabled) payload.put("routeGroupsEnabled", true);
        if (startLat != null && startLon != null) {
            JSONObject location = new JSONObject();
            location.put("lat", startLat);
            location.put("lon", startLon);
            location.put("accuracyMeters", accuracyMeters == null
                    ? 100.0 : Math.max(0.0, accuracyMeters));
            payload.put("startLocation", location);
        }
        return payload;
    }

    /** Diagnostic summary that deliberately excludes the session id and location coordinates. */
    static String createRouteLogSummary(JSONObject payload) {
        JSONObject filters = payload.optJSONObject("filters");
        JSONObject safeFilters = new JSONObject();
        if (filters != null) {
            String[] allowed = {"durationMinutes", "withChildren", "includeFood", "unusualPlaces"};
            for (String key : allowed) {
                if (filters.has(key)) {
                    try { safeFilters.put(key, filters.get(key)); } catch (Exception ignored) { }
                }
            }
        }
        String query = payload.optString("query", "").replace('\n', ' ').replace('\r', ' ');
        if (query.length() > 160) query = query.substring(0, 160) + "…";
        return "Route create payload: cityId=" + payload.optString("cityId", "")
                + " query=" + JSONObject.quote(query)
                + " filters=" + safeFilters
                + " routeGroupsEnabled=" + payload.optBoolean("routeGroupsEnabled", false)
                + " startLocationPresent=" + payload.has("startLocation");
    }

    static Result reviseRoute(String routeId, int baseVersion, String cityId,
                              String query, String sessionId) throws Exception {
        return reviseRoute(routeId, baseVersion, cityId, query, sessionId, null, null);
    }

    static Result reviseRoute(String routeId, int baseVersion, String cityId,
                              String query, String sessionId,
                              Double startLat, Double startLon) throws Exception {
        return reviseRoute(routeId, baseVersion, cityId, query, sessionId,
                startLat, startLon, 100.0);
    }

    static Result reviseRoute(String routeId, int baseVersion, String cityId,
                              String query, String sessionId,
                              Double startLat, Double startLon,
                              Double accuracyMeters) throws Exception {
        return reviseRoute(routeId, baseVersion, cityId, query, sessionId, startLat, startLon,
                accuracyMeters, new JSONObject());
    }

    static Result reviseRoute(String routeId, int baseVersion, String cityId,
                              String query, String sessionId,
                              Double startLat, Double startLon,
                              Double accuracyMeters, JSONObject filters) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("baseVersion", baseVersion);
        payload.put("mode", "CHANGE_QUERY");
        payload.put("query", query);
        payload.put("filters", filters == null ? new JSONObject() : filters);
        Result revised = send("/v1/routes/" + routeId + "/revisions", payload, sessionId, cityId);
        if (!revised.success && "NOT_FOUND".equals(revised.errorCode)) {
            Result recreated = createRoute(cityId, query, sessionId, startLat, startLon,
                    accuracyMeters, filters);
            if (recreated.success) {
                return copyRouteState(new Result(true, "Старый маршрут отсутствовал на сервере — построен новый.\n\n" +
                        recreated.message, recreated.routeId, recreated.routeVersion,
                        0, null, recreated.points, recreated.path), recreated);
            }
            return recreated;
        }
        return revised;
    }

    static Result revisePoints(String routeId, int baseVersion, String cityId,
                               List<PlaceOption> points, String sessionId,
                               boolean allowDurationOverrun) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("baseVersion", baseVersion);
        payload.put("mode", "EDIT_POINTS");
        JSONArray ids = new JSONArray();
        for (PlaceOption point : points) ids.put(point.placeId);
        payload.put("pointIds", ids);
        if (allowDurationOverrun) payload.put("allowDurationOverrun", true);
        return send("/v1/routes/" + routeId + "/revisions", payload, sessionId, cityId);
    }

    private static Result copyRouteState(Result target, Result source) {
        target.legGeometries = source.legGeometries;
        target.routeGroupsEnabled = source.routeGroupsEnabled;
        target.routeGroups = source.routeGroups;
        target.totalMinutes = source.totalMinutes;
        target.requestedMinutes = source.requestedMinutes;
        target.totalDistanceMeters = source.totalDistanceMeters;
        target.startLat = source.startLat;
        target.startLon = source.startLon;
        target.startSource = source.startSource;
        target.routeType = source.routeType;
        target.curatedExcursionId = source.curatedExcursionId;
        target.title = source.title;
        return target;
    }

    static Result chatRevision(String routeId, int baseVersion, String cityId,
                               String message, String sessionId, String previousReply) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("baseVersion", baseVersion);
        payload.put("mode", "CHAT_REVISION");
        payload.put("message", message);
        if (previousReply != null) payload.put("previousReply", previousReply);
        return sendChatRevision("/v1/routes/" + routeId + "/revisions", payload, sessionId, cityId);
    }

    private static Result sendChatRevision(String path, JSONObject payload, String sessionId,
                                           String cityId) throws Exception {
        if (!BackendConfig.isConfigured())
            return new Result(false, "Backend не подключён.", null, 0);
        long started = BackendConfig.logRequest("POST", path);
        HttpURLConnection connection = null;
        try {
            connection = open(path, "POST", sessionId);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (java.io.OutputStream out = connection.getOutputStream()) {
                out.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            BackendConfig.logResponse("POST", path, status, started);
            JSONObject response = readJson(connection, status);
            if (status >= 400) return routeError(response, status);
            if (response.has("reply")) {
                Result reply = new Result(true, response.getString("reply"),
                        response.getString("routeId"), response.getInt("routeVersion"));
                reply.conversationReply = true;
                return reply;
            }
            return routeFromJson(response, cityId);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static Result getRoute(String routeId, String cityId, String sessionId) throws Exception {
        String path = "/v1/routes/" + routeId;
        return RouteLoadRetryPolicy.execute(
                () -> getRouteResponse(path, sessionId, cityId),
                result -> result.transientFailure);
    }

    static List<GuestHistoryItem> getGuestHistory(String sessionId) throws Exception {
        if (!BackendConfig.isConfigured()) {
            throw new IllegalStateException("Backend is not configured");
        }
        String path = "/v1/routes/history";
        long startedAt = BackendConfig.logRequest("GET", path);
        HttpURLConnection connection = null;
        try {
            connection = open(path, "GET", sessionId);
            int status = connection.getResponseCode();
            BackendConfig.logResponse("GET", path, status, startedAt);
            JSONObject response = readJson(connection, status);
            if (status >= 400) {
                Result error = routeError(response, status);
                throw new IllegalStateException(error.message);
            }
            JSONArray items = response.optJSONArray("items");
            if (items == null) return Collections.emptyList();
            List<GuestHistoryItem> result = new ArrayList<>();
            for (int index = 0; index < items.length(); index++) {
                JSONObject item = items.optJSONObject(index);
                if (item == null) continue;
                result.add(new GuestHistoryItem(item.optString("routeId"),
                        item.optInt("routeVersion", 1), item.optString("cityId"),
                        item.optString("title", "Маршрут"), item.optInt("totalMinutes"),
                        item.optInt("pointCount"), item.optString("updatedAt"),
                        item.optString("walkStatus", null)));
            }
            return result;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static final class PartnerOffer {
        final String offerId, partnerBrandId, dgisPlaceId;
        final String title, description, venueName, category;
        final int walkingMinutes;
        final boolean commercial;
        final String actionType, actionLabel;

        PartnerOffer(String offerId, String partnerBrandId, String dgisPlaceId,
                     String title, String description, String venueName, String category,
                     int walkingMinutes, boolean commercial,
                     String actionType, String actionLabel) {
            this.offerId = offerId;
            this.partnerBrandId = partnerBrandId;
            this.dgisPlaceId = dgisPlaceId;
            this.title = title;
            this.description = description;
            this.venueName = venueName;
            this.category = category;
            this.walkingMinutes = walkingMinutes;
            this.commercial = commercial;
            this.actionType = actionType;
            this.actionLabel = actionLabel;
        }
    }

    static final class PartnerOfferResult {
        final boolean success;
        final String status;
        final PartnerOffer offer;

        PartnerOfferResult(boolean success, PartnerOffer offer) {
            this(success, success ? (offer == null ? "NONE" : "AVAILABLE") : "CLIENT_ERROR",
                    offer);
        }

        PartnerOfferResult(boolean success, String status, PartnerOffer offer) {
            this.success = success;
            this.status = status;
            this.offer = offer;
        }
    }

    static final class SuggestedPlaceResult {
        final boolean success;
        final String message;
        final String errorCode;
        final Result route;
        final WalkResult walk;

        SuggestedPlaceResult(boolean success, String message, String errorCode,
                             Result route, WalkResult walk) {
            this.success = success;
            this.message = message;
            this.errorCode = errorCode;
            this.route = route;
            this.walk = walk;
        }
    }

    static Result deleteRoute(String routeId, String sessionId) throws Exception {
        if (!BackendConfig.isConfigured()) {
            return new Result(false, "Сборка не подключена к backend.", null, 0);
        }
        String path = "/v1/routes/" + routeId;
        String method = "DELETE";
        long startedAt = BackendConfig.logRequest(method, path);
        HttpURLConnection connection = null;
        try {
            connection = open(path, method, sessionId);
            int status = connection.getResponseCode();
            BackendConfig.logResponse(method, path, status, startedAt);
            if (status == 204 || status == 404) {
                return new Result(true, "Маршрут сброшен.", null, 0);
            }
            JSONObject response = readJson(connection, status);
            return routeError(response, status);
        } catch (Exception error) {
            BackendConfig.logFailure(method, path, startedAt, error);
            throw error;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static WalkResult startWalk(String routeId, int routeVersion, String sessionId)
            throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("routeVersion", routeVersion);
        return sendWalk("/v1/routes/" + routeId + "/walks", "POST", payload, sessionId);
    }

    static WalkResult getWalk(String walkId, String sessionId) throws Exception {
        return sendWalk("/v1/walks/" + walkId, "GET", null, sessionId);
    }

    static PartnerOfferResult getPartnerOffer(String walkId, String sessionId)
            throws Exception {
        String path = "/v1/walks/" + walkId + "/partner-offer";
        String method = "GET";
        long startedAt = BackendConfig.logRequest(method, path);
        HttpURLConnection connection = null;
        try {
            connection = open(path, method, sessionId);
            int status = connection.getResponseCode();
            BackendConfig.logResponse(method, path, status, startedAt);
            JSONObject response = readJson(connection, status);
            if (status >= 400) return new PartnerOfferResult(false, null);
            String offerStatus = response.optString("status", "NONE");
            JSONObject value = response.optJSONObject("offer");
            if (value == null) return new PartnerOfferResult(true, offerStatus, null);
            JSONObject action = value.getJSONObject("action");
            PartnerOffer offer = new PartnerOffer(
                    value.getString("offerId"), value.getString("partnerBrandId"),
                    value.getString("dgisPlaceId"), value.getString("title"),
                    value.getString("description"), value.getString("venueName"),
                    value.getString("category"),
                    value.getInt("walkingMinutes"), value.optBoolean("isCommercial", false),
                    action.getString("type"), action.getString("label"));
            return new PartnerOfferResult(true, offerStatus, offer);
        } catch (Exception error) {
            BackendConfig.logFailure(method, path, startedAt, error);
            throw error;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static boolean dismissPartnerOffer(String walkId, String sessionId) throws Exception {
        String path = "/v1/walks/" + walkId + "/partner-offer/dismiss";
        String method = "POST";
        long startedAt = BackendConfig.logRequest(method, path);
        HttpURLConnection connection = null;
        try {
            connection = open(path, method, sessionId);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (java.io.OutputStream output = connection.getOutputStream()) {
                output.write("{}".getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            BackendConfig.logResponse(method, path, status, startedAt);
            readJson(connection, status);
            return status < 400;
        } catch (Exception error) {
            BackendConfig.logFailure(method, path, startedAt, error);
            throw error;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static SuggestedPlaceResult insertSuggestedPlace(
            String walkId, int expectedRouteVersion, String cityId,
            PartnerOffer offer, String sessionId) throws Exception {
        String path = "/v1/walks/" + walkId + "/insert-suggested-place";
        String method = "POST";
        long startedAt = BackendConfig.logRequest(method, path);
        HttpURLConnection connection = null;
        try {
            connection = open(path, method, sessionId);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            JSONObject payload = new JSONObject()
                    .put("expectedRouteVersion", expectedRouteVersion)
                    .put("partnerBrandId", offer.partnerBrandId)
                    .put("dgisPlaceId", offer.dgisPlaceId);
            byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
            try (java.io.OutputStream output = connection.getOutputStream()) {
                output.write(bytes);
            }
            int status = connection.getResponseCode();
            BackendConfig.logResponse(method, path, status, startedAt);
            JSONObject response = readJson(connection, status);
            if (status >= 400) {
                Result error = routeError(response, status);
                return new SuggestedPlaceResult(false, error.message,
                        error.errorCode, null, null);
            }
            Result updatedRoute = routeFromJson(response.getJSONObject("route"), cityId);
            WalkResult updatedWalk = walkFromJson(response.getJSONObject("walk"));
            return new SuggestedPlaceResult(true, "Заведение добавлено в маршрут",
                    null, updatedRoute, updatedWalk);
        } catch (Exception error) {
            BackendConfig.logFailure(method, path, startedAt, error);
            throw error;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static WalkResult getActiveWalk(String routeId, String sessionId) throws Exception {
        return sendWalk("/v1/routes/" + routeId + "/walks/active",
                "GET", null, sessionId);
    }

    static WalkResult getLatestWalkForRoute(String routeId, String sessionId) throws Exception {
        return sendWalk("/v1/routes/" + routeId + "/walks/latest",
                "GET", null, sessionId);
    }

    static WalkResult sendWalkPosition(String walkId, String sessionId,
                                       double lat, double lon, double accuracyMeters,
                                       long measuredAtMillis) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("lat", lat);
        payload.put("lon", lon);
        payload.put("accuracyMeters", Math.max(0.0, accuracyMeters));
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        payload.put("measuredAt", format.format(new Date(measuredAtMillis)));
        return sendWalk("/v1/walks/" + walkId + "/positions", "POST", payload, sessionId);
    }

    static WalkResult walkAction(String walkId, String sessionId, String action)
            throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("action", action);
        return sendWalk("/v1/walks/" + walkId + "/actions", "POST", payload, sessionId);
    }

    static SearchResult searchPlaces(String cityId, String query, String sessionId) throws Exception {
        if (!BackendConfig.isConfigured()) {
            return new SearchResult(false, "Сборка не подключена к backend.", 0,
                    Collections.emptyList());
        }
        String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name());
        String path = "/v1/places?cityId=" + cityId + "&q=" + encoded;
        String method = "GET";
        long startedAt = BackendConfig.logRequest(method, path);
        HttpURLConnection connection = null;
        try {
            connection = open(path, method, sessionId);
            int status = connection.getResponseCode();
            BackendConfig.logResponse(method, path, status, startedAt);
            JSONObject response = readJson(connection, status);
            if (status >= 400) {
                return searchError(response, status);
            }
            JSONArray items = response.getJSONArray("items");
            List<PlaceOption> places = new ArrayList<>();
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.getJSONObject(i);
                places.add(new PlaceOption(item.getString("placeId"), item.getString("name"),
                        item.optBoolean("isFood"), item.getDouble("lat"), item.getDouble("lon")));
            }
            String message = places.isEmpty() ? "Подходящих мест не найдено" :
                    "Найдено мест: " + places.size();
            return new SearchResult(true, message, 0, places);
        } catch (Exception error) {
            BackendConfig.logFailure(method, path, startedAt, error);
            throw error;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static Result send(String path, JSONObject payload, String sessionId,
                               String cityId) throws Exception {
        if (!BackendConfig.isConfigured()) {
            return new Result(false, "Для построения маршрута нужен адрес запущенного backend. Эта сборка пока не подключена к серверу.", null, 0);
        }
        String method = "POST";
        long startedAt = BackendConfig.logRequest(method, path);
        HttpURLConnection connection = null;
        try {
            connection = open(path, method, sessionId);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
            try (java.io.OutputStream output = connection.getOutputStream()) {
                output.write(bytes);
            }
            int status = connection.getResponseCode();
            BackendConfig.logResponse(method, path, status, startedAt);
            JSONObject response = readJson(connection, status);
            if (status >= 400) {
                return routeError(response, status);
            }
            Result result = new Result(true, routeSummary(response, cityId), response.getString("routeId"),
                    response.getInt("routeVersion"), 0, null, routePoints(response),
                    routePath(response));
            fillRouteMetrics(result, response);
            return result;
        } catch (Exception error) {
            BackendConfig.logFailure(method, path, startedAt, error);
            throw error;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static WalkResult sendWalk(String path, String method, JSONObject payload,
                                       String sessionId) throws Exception {
        if (!BackendConfig.isConfigured()) {
            return new WalkResult(false, "Сборка не подключена к backend.", null, null,
                    0, 0, false, -1, null);
        }
        long startedAt = BackendConfig.logRequest(method, path);
        HttpURLConnection connection = null;
        try {
            connection = open(path, method, sessionId);
            if (payload != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            }
            if (payload != null) {
                byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
                try (java.io.OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                }
            }
            int status = connection.getResponseCode();
            BackendConfig.logResponse(method, path, status, startedAt);
            JSONObject response = readJson(connection, status);
            if (status >= 400) {
                Result error = routeError(response, status);
                WalkResult failed = new WalkResult(false, error.message, null, null, 0, 0,
                        false, -1, error.errorCode, error.retryAfterSeconds);
                failed.transientFailure = status == 408 || status == 429 || status >= 500;
                return failed;
            }
            JSONObject walk = response.optJSONObject("walk");
            if (walk == null) walk = response;
            return walkFromJson(walk,
                    response.optBoolean("pointReached", false),
                    response.optBoolean("pointExited", false),
                    response.optBoolean("exitConfirmationPending", false),
                    response.optInt("exitThresholdMeters", 95),
                    response.has("distanceMeters") && !response.isNull("distanceMeters")
                            ? response.getInt("distanceMeters") : -1);
        } catch (Exception error) {
            BackendConfig.logFailure(method, path, startedAt, error);
            throw error;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String walkMessage(String status, int order, int remaining,
                                      boolean reached, boolean exited, String phase,
                                      int visitElapsed, int distance) {
        if (status.equals("COMPLETED")) return "Прогулка завершена — все точки пройдены.";
        if (status.equals("STOPPED")) return "Прогулка остановлена.";
        if (status.equals("PAUSED")) return "Прогулка на паузе. Осталось примерно " +
                remaining + " мин.";
        if ("VISITING".equals(phase)) {
            return "Посещение точки " + order + " · " + formatStopwatch(visitElapsed);
        }
        if (exited) return "Посещение завершено. Следующая точка: " + order;
        String prefix = reached ? "Точка достигнута. " : "";
        String distanceText = distance >= 0 ? " · до точки ≈" + distance + " м" : "";
        return prefix + "Следующая точка: " + order + distanceText +
                " · осталось примерно " + remaining + " мин.";
    }

    private static Result getRouteResponse(String path, String sessionId, String cityId) throws Exception {
        if (!BackendConfig.isConfigured()) {
            return new Result(false, "Сборка не подключена к backend.", null, 0);
        }
        String method = "GET";
        long startedAt = BackendConfig.logRequest(method, path);
        HttpURLConnection connection = null;
        try {
            connection = open(path, method, sessionId);
            int status = connection.getResponseCode();
            BackendConfig.logResponse(method, path, status, startedAt);
            JSONObject response = readJson(connection, status);
            if (status >= 400) {
                Result error = routeError(response, status);
                error.transientFailure = status == 408 || status == 429 || status >= 500;
                return error;
            }
            return routeFromJson(response, cityId);
        } catch (Exception error) {
            BackendConfig.logFailure(method, path, startedAt, error);
            throw error;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static Result routeFromJson(JSONObject response, String cityId) throws Exception {
        Result result = new Result(true, routeSummary(response, cityId),
                response.getString("routeId"), response.getInt("routeVersion"),
                0, null, routePoints(response), routePath(response));
        fillRouteMetrics(result, response);
        return result;
    }

    private static WalkResult walkFromJson(JSONObject walk) throws Exception {
        return walkFromJson(walk, false, false, false, 95, -1);
    }

    private static WalkResult walkFromJson(JSONObject walk, boolean pointReached,
                                           boolean pointExited,
                                           boolean exitConfirmationPending,
                                           int exitThresholdMeters,
                                           int distance) throws Exception {
        String walkStatus = walk.getString("status");
        int order = walk.has("currentPointOrder") && !walk.isNull("currentPointOrder")
                ? walk.getInt("currentPointOrder") : 0;
        int remaining = walk.optInt("estimatedRemainingMinutes", 0);
        String phase = walk.optString("phase", "MOVING");
        int visitElapsed = walk.optInt("visitElapsedSeconds", 0);
        String message = walkMessage(walkStatus, order, remaining, pointReached,
                pointExited, phase, visitElapsed, distance);
        return new WalkResult(true, message, walk.getString("walkId"), walkStatus,
                order, remaining, pointReached, distance, null, 0,
                phase, visitElapsed, pointExited, exitConfirmationPending,
                exitThresholdMeters);
    }

    private static String formatStopwatch(int seconds) {
        int safe = Math.max(0, seconds);
        int hours = safe / 3600;
        int minutes = (safe % 3600) / 60;
        int remainder = safe % 60;
        if (hours > 0) return String.format(Locale.US, "%d:%02d:%02d",
                hours, minutes, remainder);
        return String.format(Locale.US, "%02d:%02d", minutes, remainder);
    }

    private static HttpURLConnection open(String path, String method, String sessionId)
            throws Exception {
        HttpURLConnection connection = (HttpURLConnection) BackendConfig.endpoint(path)
                .openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(60000);
        connection.setRequestProperty("X-Device-Session", sessionId);
        connection.setRequestProperty("X-Request-Id", UUID.randomUUID().toString());
        connection.setRequestProperty("ngrok-skip-browser-warning", "true");
        return connection;
    }

    private static JSONObject readJson(HttpURLConnection connection, int status) throws Exception {
        InputStream stream = status < 400 ? connection.getInputStream() : connection.getErrorStream();
        if (stream == null) throw new IllegalStateException("Backend вернул пустой ответ");
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(64 * 1024);
        byte[] chunk = new byte[4096];
        try (InputStream input = stream) {
            int n;
            while ((n = input.read(chunk)) != -1) {
                if (buffer.size() + n > MAX_RESPONSE_BYTES) {
                    throw new IllegalStateException("Backend вернул слишком большой ответ");
                }
                buffer.write(chunk, 0, n);
            }
        }
        String body = buffer.toString("UTF-8");
        if (body.trim().isEmpty()) throw new IllegalStateException("Backend вернул пустой ответ");
        return new JSONObject(body);
    }

    private static Result routeError(JSONObject response, int status) {
        JSONObject error = response.optJSONObject("error");
        if (error == null) return new Result(false, "Ошибка сервера (" + status + ")", null, 0);
        JSONObject details = error.optJSONObject("details");
        int retryAfter = details == null ? 0 : details.optInt("retryAfterSeconds", 0);
        String code = error.optString("code");
        Result result = new Result(false, humanError(code, error.optString("message"), details),
                null, 0, retryAfter, code);
        if (details != null && "TIME_BUDGET_CONFIRMATION_REQUIRED".equals(code)) {
            result.requestedMinutes = details.optInt("requestedMinutes", -1);
            result.projectedMinutes = details.optInt("projectedMinutes", -1);
            result.overrunMinutes = details.optInt("overrunMinutes", -1);
            result.durationMode = details.optString("durationMode", "");
        }
        return result;
    }

    private static SearchResult searchError(JSONObject response, int status) {
        Result error = routeError(response, status);
        return new SearchResult(false, error.message, error.retryAfterSeconds,
                Collections.emptyList());
    }

    private static List<PlaceOption> routePoints(JSONObject response) throws Exception {
        JSONArray items = response.getJSONArray("points");
        List<PlaceOption> points = new ArrayList<>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            points.add(new PlaceOption(item.getString("placeId"),
                    item.optString("catalogId", null), item.getString("name"),
                    item.optBoolean("isFood"), item.getDouble("lat"), item.getDouble("lon")));
        }
        return points;
    }

    private static void fillRouteMetrics(Result result, JSONObject response) throws Exception {
        result.totalMinutes = response.optInt("totalMinutes", -1);
        result.requestedMinutes = response.optInt("requestedMinutes", result.totalMinutes);
        if (response.has("startLat") && !response.isNull("startLat")) {
            result.startLat = response.getDouble("startLat");
        }
        if (response.has("startLon") && !response.isNull("startLon")) {
            result.startLon = response.getDouble("startLon");
        }
        result.startSource = response.optString("startSource", "LEGACY");
        result.routeType = response.optString("routeType", "GENERATED");
        result.curatedExcursionId = response.optString("curatedExcursionId", null);
        result.title = response.optString("title", null);
        result.routeGroupsEnabled = response.optBoolean("routeGroupsEnabled", false);
        result.routeGroups = parseRouteGroups(response.optJSONArray("routeGroups"), false);
        JSONArray legs = response.optJSONArray("legs");
        if (legs == null) return;
        int distance = 0;
        List<RouteLegGeometry> legGeometries = new ArrayList<>();
        for (int i = 0; i < legs.length(); i++) {
            JSONObject leg = legs.getJSONObject(i);
            distance += leg.optInt("distanceMeters", 0);
            JSONArray geometry = leg.optJSONArray("geometry");
            List<GeoCoordinate> legPath = new ArrayList<>();
            if (geometry != null) for (int pointIndex = 0;
                    pointIndex < geometry.length(); pointIndex++) {
                JSONArray coordinate = geometry.getJSONArray(pointIndex);
                GeoCoordinate next = new GeoCoordinate(coordinate.getDouble(1),
                        coordinate.getDouble(0));
                if (legPath.isEmpty()) legPath.add(next);
                else {
                    GeoCoordinate previous = legPath.get(legPath.size() - 1);
                    if (previous.lat != next.lat || previous.lon != next.lon) {
                        legPath.add(next);
                    }
                }
            }
            legGeometries.add(new RouteLegGeometry(leg.optInt("toOrder", i + 1),
                    leg.optInt("distanceMeters", 0), leg.optInt("durationSeconds", 0),
                    compactPath(legPath, 240)));
        }
        result.totalDistanceMeters = distance;
        result.legGeometries = legGeometries;
    }

    private static List<GeoCoordinate> routePath(JSONObject response) throws Exception {
        JSONArray legs = response.getJSONArray("legs");
        List<GeoCoordinate> path = new ArrayList<>();
        for (int legIndex = 0; legIndex < legs.length(); legIndex++) {
            JSONArray geometry = legs.getJSONObject(legIndex).getJSONArray("geometry");
            for (int pointIndex = 0; pointIndex < geometry.length(); pointIndex++) {
                JSONArray coordinate = geometry.getJSONArray(pointIndex);
                GeoCoordinate next = new GeoCoordinate(coordinate.getDouble(1),
                        coordinate.getDouble(0));
                if (path.isEmpty()) {
                    path.add(next);
                } else {
                    GeoCoordinate previous = path.get(path.size() - 1);
                    if (previous.lat != next.lat || previous.lon != next.lon) path.add(next);
                }
            }
        }
        return compactPath(path, 360);
    }

    private static List<GeoCoordinate> compactPath(List<GeoCoordinate> path, int maxPoints) {
        if (path.size() <= maxPoints) return path;
        List<GeoCoordinate> compact = new ArrayList<>(maxPoints);
        int lastIndex = path.size() - 1;
        for (int position = 0; position < maxPoints; position++) {
            int index = Math.round(position * lastIndex / (float) (maxPoints - 1));
            GeoCoordinate point = path.get(index);
            if (compact.isEmpty()) {
                compact.add(point);
            } else {
                GeoCoordinate previous = compact.get(compact.size() - 1);
                if (previous.lat != point.lat || previous.lon != point.lon) compact.add(point);
            }
        }
        return compact;
    }

    private static String routeSummary(JSONObject response, String cityId) throws Exception {
        String city = cityId.equals("tula") ? "Тула" :
                (cityId.equals("moscow") ? "Москва" :
                (cityId.equals("borovsk") ? "Боровск" :
                (cityId.equals("nizhny_novgorod") ? "Нижний Новгород" : "Владимир")));
        int requested = response.optInt("requestedMinutes", response.getInt("totalMinutes"));
        int unused = response.optInt("unusedMinutes", Math.max(0, requested - response.getInt("totalMinutes")));
        boolean explicitDuration = !"default".equals(response.optString("durationSource", "default"));
        String duration = explicitDuration
                ? response.getInt("totalMinutes") + " из " + requested + " мин."
                : response.getInt("totalMinutes") + " мин.";
        StringBuilder summary = new StringBuilder("Маршрут готов: " + city + ", " + duration +
                " · версия " + response.getInt("routeVersion") + "\nПожелания: " + response.getString("query"));
        if ("DEGRADED".equals(response.optString("planningStatus"))) {
            int utilization = (int) Math.round(response.optDouble("durationUtilization", 0) * 100);
            summary.append("\nМаршрут сокращён: удалось заполнить ")
                    .append(utilization).append("% желаемого времени.");
        }
        if (unused > 0) summary.append("\nСвободный резерв: ").append(unused).append(" мин.");
        JSONObject area = response.getJSONObject("searchArea");
        summary.append("\nОбласть поиска: ").append(area.getString("label"));
        String startSource = response.optString("startSource", "LEGACY");
        if (startSource.equals("USER_GEO")) {
            summary.append("\nСтарт: геопозиция пользователя");
        } else if (startSource.equals("TEXT_ANCHOR")) {
            summary.append("\nСтарт: ориентир из пожеланий");
        } else if (startSource.equals("CITY_CENTER") || response.optBoolean("approximateStart")) {
            summary.append("\nСтарт: центр выбранного города");
        }
        if (response.has("maxWalkingMinutes") && !response.isNull("maxWalkingMinutes")) {
            summary.append("\nМаксимум одного пешего перехода: ")
                    .append(response.getInt("maxWalkingMinutes")).append(" мин.");
        }
        JSONArray points = response.getJSONArray("points");
        JSONArray legs = response.getJSONArray("legs");
        summary.append("\n\nТочки маршрута:");
        for (int i = 0; i < points.length(); i++) {
            JSONObject point = points.getJSONObject(i);
            summary.append("\n").append(i + 1).append(". ").append(point.getString("name"));
            summary.append(" — ").append(point.getInt("visitMinutes")).append(" мин.");
            if (point.optBoolean("isFood")) summary.append(" (еда)");
            String schedule = point.optString("scheduleStatus");
            if (schedule.equals("OPEN")) summary.append(" · открыто");
            if (schedule.equals("UNKNOWN")) summary.append(" · часы не указаны");
            if (i < legs.length()) {
                JSONObject leg = legs.getJSONObject(i);
                int walkingMinutes = (int) Math.ceil(leg.getInt("durationSeconds") / 60.0);
                summary.append("\n   Пешком: ").append(leg.getInt("distanceMeters"))
                        .append(" м, ≈").append(walkingMinutes).append(" мин.");
            }
        }
        JSONArray warnings = response.optJSONArray("warnings");
        if (warnings != null && warnings.length() > 0) {
            summary.append("\n\nВажно:");
            for (int i = 0; i < warnings.length(); i++) {
                summary.append("\n• ").append(warnings.getString(i));
            }
        }
        return summary.toString();
    }

    static String humanError(String code, String message) {
        return humanError(code, message, null);
    }

    static String humanError(String code, String message, JSONObject details) {
        switch (code) {
            case "GROUPED_ROUTE_EDIT_UNSUPPORTED":
                return "Маршрутная группа уже используется в прогулке. Изменение точек и вставка заведений для неё пока недоступны; разговор с помощником продолжает работать.";
            case "RATE_LIMITED": return message.isEmpty() ? "Слишком много запросов приложения. Подождите и повторите." : message;
            case "DGIS_AUTH_ERROR": return "2ГИС отклонил ключ backend. Обратитесь к администратору приложения.";
            case "DGIS_RATE_LIMIT": return message.isEmpty() ? "2ГИС временно ограничил запросы. Подождите и повторите." : message;
            case "DGIS_UNAVAILABLE": return message.isEmpty() ? "2ГИС временно недоступен. Попробуйте позже." : message;
            case "DGIS_RATE_LIMITED": return message.isEmpty() ? "2ГИС временно ограничил запросы. Подождите и повторите." : message;
            case "GEO_UNAVAILABLE": return message.isEmpty() ? "Данные 2ГИС недоступны. Попробуйте позже." : message;
            case "GEO_CONSTRAINT_NOT_FOUND": return "Не удалось найти указанную часть города. Сформулируйте район или ориентир точнее.";
            case "LLM_UNAVAILABLE": return "Разбор запроса недоступен. Проверьте ключ LLM и работу backend.";
            case "LLM_AUTH_ERROR": return "Сервер не принял ключ LLM. Проверьте настройки backend.";
            case "LLM_INVALID_RESPONSE": return "Не удалось разобрать пожелания. Попробуйте ещё раз.";
            case "QUERY_NEEDS_CLARIFICATION": return message.isEmpty() ?
                    "Уточните параметры прогулки." : message;
            case "ROUTE_NOT_FOUND": return message.isEmpty() ?
                    "Подходящих мест не найдено. Измените пожелания." : message;
            case "TIME_BUDGET_EXCEEDED": return message.isEmpty() ?
                    "Маршрут не помещается в выбранное время." : message;
            case "TIME_BUDGET_CONFIRMATION_REQUIRED": return message.isEmpty() ?
                    "Нужно подтвердить увеличение длительности маршрута." : message;
            case "VERSION_CONFLICT": return "Маршрут уже изменился. Повторите правку с актуальной версии.";
            case "ACTIVE_WALK_EXISTS": return "У вас уже есть активная прогулка. Сначала продолжите или завершите её.";
            case "WALK_NOT_ACTIVE": return "Прогулка на паузе или уже завершена.";
            case "WALK_INVALID_STATE": return message.isEmpty() ?
                    "Это действие сейчас недоступно." : message;
            case "VALIDATION_ERROR": return validationErrorMessage(message, details);
            case "UNAUTHORIZED": return "Сессия истекла. Перезапустите приложение.";
            default: return message.isEmpty() ? "Не удалось получить маршрут: " + code : message;
        }
    }

    private static String validationErrorMessage(String message, JSONObject details) {
        JSONArray errors = details == null ? null : details.optJSONArray("errors");
        if (errors != null) {
            for (int i = 0; i < errors.length(); i++) {
                JSONObject error = errors.optJSONObject(i);
                if (error == null) continue;
                String field = error.optString("field", "");
                String type = error.optString("type", "");
                if ("routeGroupsEnabled".equals(field) && type.contains("extra_forbidden")) {
                    return "Backend не поддерживает маршрутные группы. Обновите backend до версии с полем routeGroupsEnabled.";
                }
                if ("cityId".equals(field)) return "Backend отклонил выбранный город.";
                if ("query".equals(field)) return "Backend отклонил текст пожеланий. Уточните запрос.";
                if (field.startsWith("filters")) return "Backend отклонил один из фильтров маршрута.";
            }
        }
        if (BuildConfig.ROUTE_GROUPS_ENABLED && "Проверьте заполненные поля".equals(
                message == null ? "" : message.trim())) {
            return "Backend отклонил параметры маршрута. Проверьте, что backend поддерживает routeGroupsEnabled.";
        }
        if (message != null && !message.trim().isEmpty()) return message.trim();
        return "Backend отклонил параметры маршрута.";
    }
}
