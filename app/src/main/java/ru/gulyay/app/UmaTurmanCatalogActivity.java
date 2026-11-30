package ru.gulyay.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** UI-only preview catalog. Excursion cards intentionally have no route behavior yet. */
public final class UmaTurmanCatalogActivity extends Activity {
    static final String EXTRA_SESSION_ID = "sessionId";
    static final String EXTRA_START_LAT = "startLat";
    static final String EXTRA_START_LON = "startLon";
    static final String EXTRA_START_ACCURACY = "startAccuracy";
    private static final int HEADER_GREEN = 0xFF07563F;
    private static final String DRUNKEN_ROUTE_ID = "drunken-route";
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private boolean routeRequestInFlight;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(HEADER_GREEN);
        getWindow().setNavigationBarColor(0xFFFFFFFF);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(0xFFFFFFFF);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFFFFFFFF);
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        page.addView(buildHeader(), new LinearLayout.LayoutParams(-1, -2));

        LinearLayout catalog = new LinearLayout(this);
        catalog.setOrientation(LinearLayout.VERTICAL);
        catalog.setPadding(dp(16), dp(14), dp(16), dp(20));
        TextView title = label("Доступные экскурсии", 22, UiKit.TEXT, true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.bottomMargin = dp(10);
        catalog.addView(title, titleParams);

        addCuratedExcursion(catalog);

        addExcursion(catalog, "Нижегородский кремль",
                "История, легенды и главные\nвидовые точки", "≈ 1 ч 20 мин", "3,5 км");
        addExcursion(catalog, "Верхневолжская набережная",
                "Прогулка по самой красивой\nнабережной города", "≈ 1 ч 10 мин", "2,8 км");
        addExcursion(catalog, "Большая Покровская",
                "Главная пешеходная улица,\nлюди и атмосфера", "≈ 1 ч", "2,4 км");
        addExcursion(catalog, "Канатная дорога и Стрелка",
                "Панорамы, современный город\nи слияние Оки и Волги", "≈ 1 ч 30 мин", "4,1 км");
        page.addView(catalog, new LinearLayout.LayoutParams(-1, -2));

        screen.addView(buildNavigation(), new LinearLayout.LayoutParams(-1, dp(66)));
        setContentView(screen);
    }

    @Override protected void onDestroy() {
        network.shutdownNow();
        super.onDestroy();
    }

    private void addCuratedExcursion(LinearLayout parent) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(8), dp(8), dp(8), dp(8));
        card.setBackground(UiKit.bordered(0xFFF4FBF6, 0xFFB9DDC4, 18, this));
        card.setElevation(dp(2));
        card.setClickable(true);
        card.setFocusable(true);
        card.setContentDescription("Пьяный маршрут. Открыть готовую экскурсию");
        card.setOnClickListener(view -> openDrunkenRoute(card));

        FrameLayout thumbnail = new FrameLayout(this);
        thumbnail.setBackground(UiKit.gradient(
                new int[]{0xFF07563F, 0xFF158357}, 14, this));
        TextView ready = label("ГОТОВЫЙ\nМАРШРУТ", 12, 0xFFFFFFFF, true);
        ready.setGravity(Gravity.CENTER);
        thumbnail.addView(ready, new FrameLayout.LayoutParams(-1, -1));
        card.addView(thumbnail, new LinearLayout.LayoutParams(dp(88), dp(82)));

        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setPadding(dp(10), 0, dp(5), 0);
        copy.addView(label("Пьяный маршрут", 15, UiKit.TEXT, true));
        TextView description = label(
                "Авторская прогулка по барам Нижнего Новгорода с Владимиром Кристовским",
                12, UiKit.MUTED, false);
        description.setMaxLines(3);
        copy.addView(description);
        card.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView arrow = label("›", 34, UiKit.TEXT, false);
        arrow.setGravity(Gravity.CENTER);
        card.addView(arrow, new LinearLayout.LayoutParams(dp(28), -1));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(112));
        params.bottomMargin = dp(10);
        parent.addView(card, params);
    }

    private void openDrunkenRoute(View card) {
        if (routeRequestInFlight) return;
        String sessionId = getIntent().getStringExtra(EXTRA_SESSION_ID);
        if (sessionId == null || sessionId.trim().isEmpty()) {
            Toast.makeText(this, "Не удалось определить гостевую сессию", Toast.LENGTH_LONG).show();
            return;
        }
        routeRequestInFlight = true;
        card.setEnabled(false);
        Toast.makeText(this, "Строим готовый маршрут через 2ГИС…", Toast.LENGTH_SHORT).show();
        Double lat = getIntent().hasExtra(EXTRA_START_LAT)
                ? getIntent().getDoubleExtra(EXTRA_START_LAT, Double.NaN) : null;
        Double lon = getIntent().hasExtra(EXTRA_START_LON)
                ? getIntent().getDoubleExtra(EXTRA_START_LON, Double.NaN) : null;
        Double accuracy = getIntent().hasExtra(EXTRA_START_ACCURACY)
                ? getIntent().getDoubleExtra(EXTRA_START_ACCURACY, 100.0) : null;
        if (lat != null && (!Double.isFinite(lat) || lon == null || !Double.isFinite(lon))) {
            lat = null;
            lon = null;
        }
        final Double startLat = lat;
        final Double startLon = lon;
        final Double startAccuracy = accuracy;
        network.execute(() -> {
            ApiClient.Result response;
            try {
                response = ApiClient.createCuratedRoute(DRUNKEN_ROUTE_ID, sessionId,
                        startLat, startLon, startAccuracy);
            } catch (Exception error) {
                response = new ApiClient.Result(false,
                        "Не удалось связаться с DEV backend", null, 0);
            }
            ApiClient.Result result = response;
            runOnUiThread(() -> {
                routeRequestInFlight = false;
                card.setEnabled(true);
                if (!result.success) {
                    Toast.makeText(this, result.message, Toast.LENGTH_LONG).show();
                    return;
                }
                Intent map = new Intent(this, MapActivity.class);
                map.putExtra(MapActivity.EXTRA_ROUTE_ID, result.routeId);
                map.putExtra(MapActivity.EXTRA_ROUTE_VERSION, result.routeVersion);
                map.putExtra(MapActivity.EXTRA_CITY_ID, "nizhny_novgorod");
                map.putExtra(MapActivity.EXTRA_SESSION_ID, sessionId);
                map.putExtra(MapActivity.EXTRA_ROUTE_SNAPSHOT, ApiClient.routeSnapshot(result));
                map.putExtra(MapActivity.EXTRA_HISTORY_READ_ONLY, false);
                if (startLat != null && startLon != null) {
                    map.putExtra(MapActivity.EXTRA_USER_LAT, startLat);
                    map.putExtra(MapActivity.EXTRA_USER_LON, startLon);
                }
                startActivity(map);
            });
        });
    }

    private View buildHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(14), dp(8), dp(14), dp(12));
        header.setBackground(UiKit.verticalGradient(
                new int[]{HEADER_GREEN, 0xFF064832}, 0, this));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Button back = new Button(this);
        back.setText("‹");
        back.setTextSize(34);
        back.setTextColor(0xFFFFFFFF);
        back.setGravity(Gravity.CENTER);
        back.setBackgroundColor(0x00000000);
        back.setMinWidth(0);
        back.setMinHeight(0);
        back.setPadding(0, 0, 0, 0);
        back.setContentDescription("Назад к выбору режима");
        back.setOnClickListener(view -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(38), dp(42)));

        TextView brand = label("Гуляй", 27, 0xFFFFFFFF, true);
        brand.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_walk, 0, 0, 0);
        brand.setCompoundDrawablePadding(dp(7));
        top.addView(brand, new LinearLayout.LayoutParams(0, -2, 1f));
        header.addView(top, new LinearLayout.LayoutParams(-1, -2));

        TextView city = label("Нижний Новгород   ⌄", 14, UiKit.TEXT, true);
        city.setGravity(Gravity.CENTER);
        city.setBackground(UiKit.rounded(0xFFFFFFFF, 22, this));
        city.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_location, 0, 0, 0);
        city.setCompoundDrawablePadding(dp(6));
        city.setContentDescription("Выбран город: Нижний Новгород");
        city.setOnClickListener(view -> finish());
        LinearLayout.LayoutParams cityParams = new LinearLayout.LayoutParams(dp(210), dp(42));
        cityParams.leftMargin = dp(38);
        cityParams.bottomMargin = dp(8);
        header.addView(city, cityParams);

        ImageView campaign = new ImageView(this);
        campaign.setImageResource(R.drawable.nizhny_uma_turman_mode);
        campaign.setScaleType(ImageView.ScaleType.FIT_CENTER);
        campaign.setAdjustViewBounds(true);
        campaign.setContentDescription("Ума Турман. Авторские экскурсии по Нижнему Новгороду");
        header.addView(campaign, new LinearLayout.LayoutParams(-1, -2));
        return header;
    }

    private void addExcursion(LinearLayout parent, String title, String description,
                              String duration, String distance) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(8), dp(8), dp(8), dp(8));
        card.setBackground(UiKit.bordered(0xFFFFFFFF, 0xFFE4EBE6, 18, this));
        card.setElevation(dp(2));
        card.setClickable(true);
        card.setFocusable(true);
        card.setContentDescription(title + ". Демонстрационная карточка");
        card.setOnClickListener(view -> { /* Routes are intentionally not connected yet. */ });

        FrameLayout thumbnail = new FrameLayout(this);
        thumbnail.setBackground(UiKit.gradient(
                new int[]{0xFFE2F5E8, 0xFFF3FBF5}, 14, this));
        ImageView marker = new ImageView(this);
        marker.setImageResource(R.drawable.ic_location);
        marker.setAlpha(0.55f);
        FrameLayout.LayoutParams markerParams = new FrameLayout.LayoutParams(
                dp(34), dp(34), Gravity.CENTER);
        thumbnail.addView(marker, markerParams);
        card.addView(thumbnail, new LinearLayout.LayoutParams(dp(88), dp(82)));

        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setPadding(dp(10), 0, dp(5), 0);
        copy.addView(label(title, 15, UiKit.TEXT, true));
        TextView descriptionView = label(description, 12, UiKit.MUTED, false);
        descriptionView.setLineSpacing(0, 0.95f);
        copy.addView(descriptionView);
        LinearLayout facts = new LinearLayout(this);
        facts.setGravity(Gravity.CENTER_VERTICAL);
        TextView time = label("◷  " + duration, 11, UiKit.TEXT, true);
        TextView length = label(distance, 11, UiKit.TEXT, true);
        length.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_walk, 0, 0, 0);
        length.setCompoundDrawablePadding(dp(4));
        facts.addView(time, new LinearLayout.LayoutParams(0, -2, 1f));
        facts.addView(length, new LinearLayout.LayoutParams(0, -2, 1f));
        copy.addView(facts);
        card.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView arrow = label("›", 34, UiKit.TEXT, false);
        arrow.setGravity(Gravity.CENTER);
        card.addView(arrow, new LinearLayout.LayoutParams(dp(28), -1));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(106));
        params.bottomMargin = dp(10);
        parent.addView(card, params);
    }

    private View buildNavigation() {
        LinearLayout navigation = new LinearLayout(this);
        navigation.setGravity(Gravity.CENTER);
        navigation.setPadding(dp(20), dp(3), dp(20), dp(3));
        navigation.setElevation(dp(8));
        navigation.setBackground(UiKit.bordered(0xFFFFFFFF, 0xFFE6EAE7, 0, this));

        Button home = navigationTab("Главная", UiKit.GREEN, R.drawable.ic_home);
        home.setOnClickListener(view -> finish());
        Button profile = navigationTab("Профиль", UiKit.MUTED, R.drawable.ic_profile);
        navigation.addView(home, new LinearLayout.LayoutParams(0, -1, 1f));
        navigation.addView(profile, new LinearLayout.LayoutParams(0, -1, 1f));
        return navigation;
    }

    private Button navigationTab(String text, int color, int icon) {
        Button tab = new Button(this);
        tab.setText(text);
        tab.setTextColor(color);
        tab.setTextSize(12);
        tab.setAllCaps(false);
        tab.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        tab.setGravity(Gravity.CENTER);
        tab.setBackgroundColor(0x00000000);
        tab.setCompoundDrawablesWithIntrinsicBounds(0, icon, 0, 0);
        tab.setCompoundDrawablePadding(dp(1));
        tab.setMinHeight(0);
        tab.setMinWidth(0);
        return tab;
    }

    private TextView label(String text, float size, int color, boolean bold) {
        TextView view = UiKit.label(this, text, size, color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private int dp(float value) {
        return UiKit.dp(this, value);
    }
}
