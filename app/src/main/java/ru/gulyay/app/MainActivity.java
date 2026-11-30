package ru.gulyay.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final String SUBMIT_LABEL = "Составить маршрут  →";
    private static final String[] CITY_LABELS = {
            "Локация не определена", "Тула", "Владимир", "Москва",
            "Боровск, Калужская область", "Нижний Новгород"
    };
    private static final int LOCATION_PERMISSION_REQUEST = 75;
    private static final int ROUTE_SCREEN_REQUEST = 76;
    private static final int ROUTE_CHAT_REQUEST = 77;
    private static final long GEO_ATTEMPT_WINDOW_MILLIS = 60_000L;
    private static final String ROUTE_LIFECYCLE_PREFERENCES = "route_lifecycle";
    private static final String FINISHED_ROUTE_ID = "finishedRouteId";
    private static final String PREFERRED_CITY_ID = "preferredCityId";
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private Spinner city;
    private FrameLayout cityPicker;
    private TextView cityArrow;
    private PopupWindow cityMenu;
    private ImageView heroImage;
    private EditText query;
    private TextView result;
    private Button submit;
    private Button returnToRouteButton;
    private LinearLayout routeActions;
    private LinearLayout routeCard;
    private TextView routeCardTitle;
    private TextView routeCardSubtitle;
    private TextView routeCardActivity;
    private TextView routeCardIcon;
    private LinearLayout guestHistoryList;
    private ScrollView guestHistoryScroll;
    private TextView guestHistoryStatus;
    private LinearLayout nizhnyModeSelection;
    private LinearLayout customWalkCard;
    private TextView filtersTitle;
    private LinearLayout filters;
    private Button nizhnyModeBackButton;
    private boolean nizhnyCustomWalkMode;
    // Incremented on the UI thread. A late network response must not redraw a
    // route list that has since been refreshed for another route.
    private int guestHistoryRequestGeneration;
    // Changes whenever the in-memory route is replaced or detached. Route id
    // alone is insufficient when the user returns to the same id after a revision.
    private int routeLifecycleGeneration;
    private LinearLayout selectedFilters;
    private Button durationFilterButton, childrenFilterButton, foodFilterButton, unusualFilterButton;
    private boolean filterTwoHours, filterChildren, filterFood, filterUnusual;
    private boolean quickFiltersDirty;
    private boolean routeFinished;
    // A route lifecycle is server-authoritative.  Preferences only provide a
    // recovery hint after process death until this flag is set by a server read.
    private boolean walkStateVerified;
    private boolean walkStateSyncInFlight;
    private boolean openSnapshotAfterWalkSyncFailure;
    private String walkStateError;
    private String currentWalkStatus;
    private Button routeControlButton;
    private Button editPointsButton;
    private Button findPlaceButton;
    private Button addPlaceButton;
    private Button applyPointsButton;
    private Button mapButton;
    private Button startWalkButton;
    private Button resetRouteButton;
    private Button locationButton;
    private LinearLayout pointEditor;
    private Spinner routePointSpinner;
    private Spinner foundPlaceSpinner;
    private EditText placeSearch;
    private TextView editorStatus;
    private TextView pendingPoints;
    private TextView locationStatus;
    private final List<ApiClient.PlaceOption> currentPoints = new ArrayList<>();
    private final List<ApiClient.PlaceOption> foundPlaces = new ArrayList<>();
    private boolean requestInFlight;
    private String routeId;
    private int routeVersion;
    private String routeCityId;
    private String lastSuccessfulResult;
    private String routeSnapshot;
    private long retryAllowedAtMillis;
    private Double startLat;
    private Double startLon;
    private Double startAccuracyMeters;
    private long startMeasuredAtMillis;
    private boolean routeLocationDirty;
    private LocationManager locationManager;
    private LocationListener locationListener;
    private Runnable locationTimeout;
    private boolean locationResolved;
    private boolean citySelectedManually;
    private boolean cityTouchInProgress;
    private boolean queryEditMode;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        BackendConfig.logSelection();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().setStatusBarColor(0xFFFFFFFF);
        getWindow().setNavigationBarColor(0xFFFFFFFF);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(0xFFFFFFFF);

        ScrollView pageScroll = new ScrollView(this);
        pageScroll.setFillViewport(true);
        pageScroll.setClipToPadding(false);
        pageScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFFFFFFFF);
        pageScroll.addView(page, new ScrollView.LayoutParams(-1, -2));
        column.addView(pageScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        int p = UiKit.dp(this, 20);
        int screenHeightDp = getResources().getConfiguration().screenHeightDp;
        boolean compact = screenHeightDp <= 720;
        boolean veryCompact = screenHeightDp <= 640;
        FrameLayout hero = new FrameLayout(this);
        hero.setBackground(UiKit.hero(this));
        page.addView(hero, new LinearLayout.LayoutParams(
                -1, UiKit.dp(this, veryCompact ? 230 : (compact ? 255 : 290))));

        heroImage = new ImageView(this);
        heroImage.setImageResource(R.drawable.moscow_hero);
        heroImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroImage.setAlpha(1f);
        heroImage.setVisibility(View.GONE);
        hero.addView(heroImage, new FrameLayout.LayoutParams(-1, -1));
        View heroLeftScrim = new View(this);
        heroLeftScrim.setBackground(UiKit.gradient(
                new int[]{0xB8FFFFFF, 0x48FFFFFF, 0x00FFFFFF}, 0, this));
        hero.addView(heroLeftScrim, new FrameLayout.LayoutParams(-1, -1));
        View heroFade = new View(this);
        heroFade.setBackground(UiKit.verticalGradient(
                new int[]{0x00FFFFFF, 0x20FFFFFF, 0xFFFFFFFF}, 0, this));
        hero.addView(heroFade, new FrameLayout.LayoutParams(-1, -1));

        TextView brand = UiKit.label(this, "Гуляй", compact ? 29 : 32, UiKit.GREEN_DARK);
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        brand.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_walk, 0, 0, 0);
        brand.setCompoundDrawablePadding(UiKit.dp(this, 8));
        FrameLayout.LayoutParams brandParams = new FrameLayout.LayoutParams(-2, -2);
        brandParams.leftMargin = p;
        brandParams.topMargin = UiKit.dp(this, compact ? 12 : 18);
        hero.addView(brand, brandParams);

        cityPicker = new FrameLayout(this);
        cityPicker.setElevation(UiKit.dp(this, 3));
        cityPicker.setBackground(UiKit.rounded(0xF7FFFFFF, 24, this));
        city = new Spinner(this);
        city.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                CITY_LABELS));
        city.setPadding(UiKit.dp(this, 46), 0, UiKit.dp(this, 42), 0);
        city.setBackgroundColor(0x00000000);
        city.setClickable(false);
        city.setFocusable(false);
        city.setLongClickable(false);
        cityPicker.addView(city, new FrameLayout.LayoutParams(-1, -1));
        ImageView cityPin = new ImageView(this);
        cityPin.setImageResource(R.drawable.ic_location);
        FrameLayout.LayoutParams cityPinParams = new FrameLayout.LayoutParams(
                UiKit.dp(this, 24), UiKit.dp(this, 24), Gravity.START | Gravity.CENTER_VERTICAL);
        cityPinParams.leftMargin = UiKit.dp(this, 14);
        cityPicker.addView(cityPin, cityPinParams);
        cityArrow = UiKit.label(this, "⌄", 22, UiKit.TEXT);
        cityArrow.setGravity(Gravity.CENTER);
        cityArrow.setClickable(true);
        cityArrow.setOnClickListener(view -> toggleCityMenu());
        FrameLayout.LayoutParams arrowParams = new FrameLayout.LayoutParams(
                UiKit.dp(this, 48), -1, Gravity.END | Gravity.CENTER_VERTICAL);
        cityPicker.addView(cityArrow, arrowParams);
        View cityTapTarget = new View(this);
        cityTapTarget.setClickable(true);
        cityTapTarget.setFocusable(true);
        cityTapTarget.setContentDescription("Открыть список городов");
        cityTapTarget.setOnClickListener(view -> toggleCityMenu());
        cityPicker.addView(cityTapTarget, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams cityParams = new FrameLayout.LayoutParams(
                UiKit.dp(this, compact ? 200 : 220), UiKit.dp(this, 52), Gravity.TOP | Gravity.START);
        cityParams.setMargins(p, UiKit.dp(this, compact ? 58 : 70), 0, 0);
        hero.addView(cityPicker, cityParams);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(p, 0, p, UiKit.dp(this, 16));
        page.addView(content, new LinearLayout.LayoutParams(-1, -2));
        TextView heading = UiKit.label(this, "Куда отправимся\nсегодня?", compact ? 28 : 32, UiKit.TEXT);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setLineSpacing(0, 0.95f);
        FrameLayout.LayoutParams headingParams = new FrameLayout.LayoutParams(-2, -2,
                Gravity.START | Gravity.BOTTOM);
        headingParams.setMargins(p, 0, p, UiKit.dp(this, 12));
        hero.addView(heading, headingParams);

        locationButton = new Button(this);
        locationButton.setText("Обновить геопозицию");
        locationStatus = new TextView(this);
        locationStatus.setText("Определяем город. Если не получится — выберите его в списке.");
        locationStatus.setTextColor(UiKit.MUTED);
        locationStatus.setTextSize(12);
        locationStatus.setMaxLines(2);
        locationStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        locationStatus.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 5),
                UiKit.dp(this, 4), UiKit.dp(this, 7));
        content.addView(locationStatus, new LinearLayout.LayoutParams(-1, -2));
        locationButton.setVisibility(View.VISIBLE);

        selectedFilters = new LinearLayout(this);
        selectedFilters.setOrientation(LinearLayout.HORIZONTAL);
        selectedFilters.setGravity(Gravity.CENTER_VERTICAL);
        selectedFilters.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 3), UiKit.dp(this, 4), 0);
        selectedFilters.setVisibility(View.GONE);
        content.addView(selectedFilters, new LinearLayout.LayoutParams(-1, UiKit.dp(this, 38)));

        nizhnyModeSelection = new LinearLayout(this);
        nizhnyModeSelection.setOrientation(LinearLayout.VERTICAL);
        TextView nizhnyModeTitle = UiKit.label(this, "Выберите режим прогулки",
                compact ? 21 : 23, UiKit.TEXT);
        nizhnyModeTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        nizhnyModeTitle.setPadding(0, UiKit.dp(this, 2), 0, UiKit.dp(this, 10));
        nizhnyModeSelection.addView(nizhnyModeTitle,
                new LinearLayout.LayoutParams(-1, -2));

        int modeCardWidthDp = Math.max(280,
                getResources().getConfiguration().screenWidthDp - 40);
        int modeCardHeight = UiKit.dp(this,
                Math.round(modeCardWidthDp * 742f / 1878f));
        ImageView customWalkModeCard = new ImageView(this);
        customWalkModeCard.setImageResource(R.drawable.nizhny_custom_walk_mode);
        customWalkModeCard.setScaleType(ImageView.ScaleType.FIT_CENTER);
        customWalkModeCard.setBackground(UiKit.rounded(0xFFF1FBF5, 22, this));
        customWalkModeCard.setClipToOutline(true);
        customWalkModeCard.setClickable(true);
        customWalkModeCard.setFocusable(true);
        customWalkModeCard.setContentDescription("Своя прогулка. Открыть генератор маршрута");
        customWalkModeCard.setOnClickListener(view -> openNizhnyCustomWalkMode());
        LinearLayout.LayoutParams customModeParams = new LinearLayout.LayoutParams(
                -1, modeCardHeight);
        customModeParams.bottomMargin = UiKit.dp(this, 12);
        nizhnyModeSelection.addView(customWalkModeCard, customModeParams);

        ImageView umaTurmanModeCard = new ImageView(this);
        umaTurmanModeCard.setImageResource(R.drawable.nizhny_uma_turman_mode);
        umaTurmanModeCard.setScaleType(ImageView.ScaleType.FIT_CENTER);
        umaTurmanModeCard.setBackground(UiKit.rounded(UiKit.GREEN_DARK, 22, this));
        umaTurmanModeCard.setClipToOutline(true);
        umaTurmanModeCard.setClickable(true);
        umaTurmanModeCard.setFocusable(true);
        umaTurmanModeCard.setContentDescription("Ума Турман. Открыть каталог экскурсий");
        umaTurmanModeCard.setOnClickListener(view -> {
            if ("nizhny_novgorod".equals(selectedCityId())) {
                Intent catalog = new Intent(this, UmaTurmanCatalogActivity.class);
                catalog.putExtra(UmaTurmanCatalogActivity.EXTRA_SESSION_ID, sessionId());
                if (currentStartLocationIsUsable()) {
                    catalog.putExtra(UmaTurmanCatalogActivity.EXTRA_START_LAT, startLat);
                    catalog.putExtra(UmaTurmanCatalogActivity.EXTRA_START_LON, startLon);
                    catalog.putExtra(UmaTurmanCatalogActivity.EXTRA_START_ACCURACY,
                            startAccuracyMeters);
                }
                startActivity(catalog);
            }
        });
        LinearLayout.LayoutParams umaModeParams = new LinearLayout.LayoutParams(
                -1, modeCardHeight);
        umaModeParams.bottomMargin = UiKit.dp(this, 20);
        nizhnyModeSelection.addView(umaTurmanModeCard, umaModeParams);
        nizhnyModeSelection.setVisibility(View.GONE);
        content.addView(nizhnyModeSelection, new LinearLayout.LayoutParams(-1, -2));

        nizhnyModeBackButton = UiKit.button(this, "←  К выбору режимов", 0xFFF1FBF5,
                UiKit.GREEN_DARK);
        nizhnyModeBackButton.setTextSize(14);
        nizhnyModeBackButton.setGravity(Gravity.CENTER_VERTICAL);
        nizhnyModeBackButton.setMinHeight(0);
        nizhnyModeBackButton.setMinWidth(0);
        nizhnyModeBackButton.setElevation(0f);
        nizhnyModeBackButton.setStateListAnimator(null);
        nizhnyModeBackButton.setOnClickListener(view -> showNizhnyModeSelection());
        nizhnyModeBackButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams nizhnyBackParams = new LinearLayout.LayoutParams(
                -1, UiKit.dp(this, 44));
        nizhnyBackParams.bottomMargin = UiKit.dp(this, 10);
        content.addView(nizhnyModeBackButton, nizhnyBackParams);

        customWalkCard = new LinearLayout(this);
        customWalkCard.setOrientation(LinearLayout.VERTICAL);
        customWalkCard.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 14),
                UiKit.dp(this, 14), UiKit.dp(this, 14));
        customWalkCard.setBackground(UiKit.gradient(
                new int[]{0xFFF1FBF5, 0xFFE6F8EB, 0xFFF8FFF9}, 24, this));
        customWalkCard.setElevation(UiKit.dp(this, 3));

        FrameLayout cardIntro = new FrameLayout(this);
        LinearLayout cardText = new LinearLayout(this);
        cardText.setOrientation(LinearLayout.VERTICAL);
        cardText.setPadding(0, 0, UiKit.dp(this, compact ? 106 : 132), 0);
        TextView cardTitle = UiKit.label(this, "Своя прогулка", compact ? 23 : 25, UiKit.TEXT);
        cardTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        cardTitle.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_sparkles, 0, 0, 0);
        cardTitle.setCompoundDrawablePadding(UiKit.dp(this, 8));
        cardText.addView(cardTitle);
        TextView cardSubtitle = UiKit.label(this, "Маршрут по вашим интересам", 15, UiKit.TEXT);
        cardText.addView(cardSubtitle);
        TextView cardDescription = UiKit.label(this,
                "Опишите, что хотите посмотреть,\nа мы соберём прогулку", 14, UiKit.MUTED);
        cardDescription.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 10));
        cardText.addView(cardDescription);
        cardIntro.addView(cardText, new FrameLayout.LayoutParams(-1, -2));
        ImageView routeIllustration = new ImageView(this);
        routeIllustration.setImageResource(R.drawable.walk_route_illustration);
        routeIllustration.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        routeIllustration.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams illustrationParams = new FrameLayout.LayoutParams(
                UiKit.dp(this, compact ? 120 : 148), UiKit.dp(this, compact ? 102 : 118),
                Gravity.END | Gravity.BOTTOM);
        illustrationParams.rightMargin = UiKit.dp(this, -7);
        cardIntro.addView(routeIllustration, illustrationParams);
        customWalkCard.addView(cardIntro, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout queryBox = new FrameLayout(this);
        queryBox.setBackground(UiKit.bordered(0xFFFFFFFF, 0xFFD1D5DB, 13, this));
        query = new EditText(this);
        query.setHint("Например: красивые места, кофе и прогулка на 2 часа");
        query.setMinLines(1);
        query.setMaxLines(2);
        query.setTextSize(14);
        query.setGravity(Gravity.CENTER_VERTICAL);
        query.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_edit, 0, 0, 0);
        query.setCompoundDrawablePadding(UiKit.dp(this, 10));
        query.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 7),
                UiKit.dp(this, 12), UiKit.dp(this, 7));
        query.setBackgroundColor(0x00000000);
        queryBox.addView(query, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams queryParams = new LinearLayout.LayoutParams(
                -1, UiKit.dp(this, compact ? 54 : 58));
        customWalkCard.addView(queryBox, queryParams);

        submit = UiKit.button(this, SUBMIT_LABEL, UiKit.GREEN, 0xFFFFFFFF);
        submit.setTextSize(16);
        submit.setMinWidth(0);
        submit.setMinHeight(0);
        submit.setElevation(0f);
        submit.setStateListAnimator(null);
        submit.setPadding(0, 0, 0, 0);
        submit.setBackground(UiKit.gradient(new int[]{0xFF0F9F3D, 0xFF20B94D}, 24, this));
        LinearLayout.LayoutParams submitParams = new LinearLayout.LayoutParams(
                -1, UiKit.dp(this, 52));
        submitParams.topMargin = UiKit.dp(this, 10);
        customWalkCard.addView(submit, submitParams);
        LinearLayout.LayoutParams customCardParams = new LinearLayout.LayoutParams(-1, -2);
        customCardParams.topMargin = UiKit.dp(this, 2);
        customCardParams.bottomMargin = UiKit.dp(this, 18);
        content.addView(customWalkCard, customCardParams);

        filtersTitle = UiKit.label(this, "Быстрые фильтры", compact ? 21 : 23, UiKit.TEXT);
        filtersTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        filtersTitle.setPadding(0, 0, 0, UiKit.dp(this, 10));
        content.addView(filtersTitle);
        filters = new LinearLayout(this);
        filters.setOrientation(LinearLayout.HORIZONTAL);
        filters.setBaselineAligned(false);
        durationFilterButton = addFilterButton(filters, "На 2 часа", UiKit.GREEN);
        durationFilterButton.setCompoundDrawablesWithIntrinsicBounds(0, R.drawable.ic_clock, 0, 0);
        childrenFilterButton = addFilterButton(filters, "С детьми", UiKit.GREEN);
        childrenFilterButton.setCompoundDrawablesWithIntrinsicBounds(0, R.drawable.ic_people, 0, 0);
        foodFilterButton = addFilterButton(filters, "Хочу поесть", 0xFFFF8A00);
        foodFilterButton.setCompoundDrawablesWithIntrinsicBounds(0, R.drawable.ic_food, 0, 0);
        unusualFilterButton = addFilterButton(filters, "★  Необычные места", UiKit.GREEN);
        unusualFilterButton.setVisibility(View.GONE);
        refreshFilterUi();
        LinearLayout.LayoutParams filtersParams = new LinearLayout.LayoutParams(
                -1, UiKit.dp(this, compact ? 94 : 104));
        filtersParams.bottomMargin = UiKit.dp(this, 20);
        content.addView(filters, filtersParams);

        returnToRouteButton = UiKit.button(this, "Вернуться к маршруту", UiKit.SOFT,
                UiKit.GREEN_DARK);
        returnToRouteButton.setTextSize(compact ? 12 : 13);
        returnToRouteButton.setSingleLine(true);
        returnToRouteButton.setMinWidth(0);
        returnToRouteButton.setMinHeight(0);
        returnToRouteButton.setElevation(0f);
        returnToRouteButton.setStateListAnimator(null);
        returnToRouteButton.setPadding(UiKit.dp(this, 4), 0, UiKit.dp(this, 4), 0);
        returnToRouteButton.setVisibility(View.GONE);
        routeActions = new LinearLayout(this);
        routeActions.setOrientation(LinearLayout.HORIZONTAL);
        routeActions.setGravity(Gravity.CENTER_VERTICAL);
        routeActions.setBaselineAligned(false);
        routeActions.setClipChildren(true);
        routeActions.setClipToPadding(true);
        LinearLayout.LayoutParams returnParams = new LinearLayout.LayoutParams(
                0, UiKit.dp(this, compact ? 48 : 54), 1.18f);
        routeActions.addView(returnToRouteButton, returnParams);
        routeActions.setVisibility(View.GONE);
        routeCard = new LinearLayout(this);
        routeCard.setOrientation(LinearLayout.HORIZONTAL);
        routeCard.setGravity(Gravity.CENTER_VERTICAL);
        routeCard.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10),
                UiKit.dp(this, 8), UiKit.dp(this, 9));
        routeCard.setBackground(UiKit.gradient(
                new int[]{0xFFF1FBF5, 0xFFF9FDFA}, 18, this));
        routeCardIcon = UiKit.label(this, "", 18, UiKit.GREEN);
        routeCardIcon.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        routeCardIcon.setGravity(Gravity.CENTER);
        routeCardIcon.setCompoundDrawablesWithIntrinsicBounds(0, R.drawable.ic_footsteps, 0, 0);
        routeCardIcon.setBackground(UiKit.rounded(0xFFDDF8E4, 16, this));
        routeCardIcon.setVisibility(View.GONE);
        LinearLayout.LayoutParams routeIconParams = new LinearLayout.LayoutParams(
                UiKit.dp(this, 48), UiKit.dp(this, 48));
        routeIconParams.rightMargin = UiKit.dp(this, 10);
        routeCard.addView(routeCardIcon, routeIconParams);
        LinearLayout routeCardText = new LinearLayout(this);
        routeCardText.setOrientation(LinearLayout.VERTICAL);
        routeCardTitle = UiKit.label(this, "Маршрут готов", compact ? 15 : 16, UiKit.TEXT);
        routeCardTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        routeCardSubtitle = UiKit.label(this, "Откройте маршрут или начните прогулку",
                compact ? 12 : 13, UiKit.MUTED);
        routeCardSubtitle.setMaxLines(1);
        routeCardSubtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        routeCardActivity = UiKit.label(this, "", compact ? 12 : 13, UiKit.RED);
        routeCardActivity.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        routeCardActivity.setVisibility(View.GONE);
        routeCardText.addView(routeCardTitle);
        routeCardText.addView(routeCardSubtitle);
        routeCardText.addView(routeCardActivity);
        routeCard.addView(routeCardText, new LinearLayout.LayoutParams(0, -2, 1f));
        routeControlButton = UiKit.button(this, "⋮", 0x00FFFFFF, UiKit.GREEN_DARK);
        routeControlButton.setTextSize(24);
        routeControlButton.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        routeControlButton.setMinWidth(0);
        routeControlButton.setMinHeight(0);
        routeControlButton.setContentDescription("Начать прогулку или отменить маршрут");
        routeControlButton.setPadding(UiKit.dp(this, 8), 0, UiKit.dp(this, 8), 0);
        routeCard.addView(routeControlButton, new LinearLayout.LayoutParams(
                UiKit.dp(this, compact ? 88 : 96), UiKit.dp(this, compact ? 42 : 46)));
        routeCard.setVisibility(View.GONE);
        LinearLayout.LayoutParams routeCardParams = new LinearLayout.LayoutParams(
                -1, UiKit.dp(this, compact ? 70 : 76));
        routeCardParams.topMargin = UiKit.dp(this, compact ? 4 : 8);
        routeCardParams.bottomMargin = UiKit.dp(this, 4);
        result = new TextView(this);
        result.setTextSize(12);
        result.setTextColor(UiKit.MUTED);
        result.setMaxLines(2);
        result.setEllipsize(android.text.TextUtils.TruncateAt.END);
        result.setPadding(UiKit.dp(this, 2), UiKit.dp(this, 5), UiKit.dp(this, 2),
                UiKit.dp(this, 8));
        content.addView(result, new LinearLayout.LayoutParams(-1, -2));

        TextView historyTitle = UiKit.label(this, "История маршрутов",
                compact ? 21 : 23, UiKit.TEXT);
        historyTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        historyTitle.setPadding(0, 0, 0, UiKit.dp(this, 8));
        content.addView(historyTitle);
        guestHistoryScroll = new ScrollView(this);
        guestHistoryScroll.setFillViewport(false);
        guestHistoryScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        guestHistoryScroll.setVerticalScrollBarEnabled(false);
        LinearLayout historyStack = new LinearLayout(this);
        historyStack.setOrientation(LinearLayout.VERTICAL);
        historyStack.addView(routeCard, routeCardParams);
        guestHistoryList = new LinearLayout(this);
        guestHistoryList.setOrientation(LinearLayout.VERTICAL);
        historyStack.addView(guestHistoryList, new LinearLayout.LayoutParams(-1, -2));
        guestHistoryStatus = UiKit.label(this, "", 13, UiKit.MUTED);
        guestHistoryStatus.setVisibility(View.GONE);
        guestHistoryStatus.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 6),
                UiKit.dp(this, 4), UiKit.dp(this, 6));
        historyStack.addView(guestHistoryStatus, new LinearLayout.LayoutParams(-1, -2));
        TextView history = UiKit.label(this,
                "Маршрут строится с учётом ваших интересов, времени и текущей локации.", 13, UiKit.TEXT);
        history.setGravity(Gravity.CENTER_VERTICAL);
        history.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_location, 0, 0, 0);
        history.setCompoundDrawablePadding(UiKit.dp(this, 10));
        history.setPadding(UiKit.dp(this, 14), UiKit.dp(this, 8),
                UiKit.dp(this, 12), UiKit.dp(this, 8));
        history.setBackground(UiKit.gradient(new int[]{0xFFF1FBF5, 0xFFE9F8EC}, 18, this));
        LinearLayout.LayoutParams historyParams = new LinearLayout.LayoutParams(
                -1, UiKit.dp(this, compact ? 62 : 68));
        historyParams.topMargin = UiKit.dp(this, 14);
        historyStack.addView(history, historyParams);
        guestHistoryScroll.addView(historyStack, new ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams guestHistoryParams = new LinearLayout.LayoutParams(
                -1, -2);
        guestHistoryParams.topMargin = UiKit.dp(this, 3);
        guestHistoryParams.bottomMargin = UiKit.dp(this, 8);
        content.addView(guestHistoryScroll, guestHistoryParams);

        editPointsButton = new Button(this);
        editPointsButton.setText("Редактировать точки");
        editPointsButton.setEnabled(false);
        content.addView(editPointsButton);
        startWalkButton = new Button(this);
        startWalkButton.setText("Начать прогулку");
        startWalkButton.setEnabled(false);
        startWalkButton.setVisibility(View.GONE);
        content.addView(startWalkButton);
        mapButton = new Button(this);
        mapButton.setText("Показать на карте 2ГИС");
        mapButton.setEnabled(false);
        content.addView(mapButton);
        resetRouteButton = new Button(this);
        resetRouteButton.setText("Сбросить маршрут");
        resetRouteButton.setVisibility(View.GONE);
        content.addView(resetRouteButton);
        pointEditor = new LinearLayout(this);
        pointEditor.setOrientation(LinearLayout.VERTICAL);
        pointEditor.setVisibility(View.GONE);
        TextView editorTitle = new TextView(this);
        editorTitle.setText("Выберите точку: её можно удалить или передвинуть. Поиск добавляет только реальные места 2ГИС.");
        pointEditor.addView(editorTitle);
        routePointSpinner = new Spinner(this);
        pointEditor.addView(routePointSpinner);
        LinearLayout orderButtons = new LinearLayout(this);
        Button moveUp = new Button(this);
        moveUp.setText("Выше");
        Button moveDown = new Button(this);
        moveDown.setText("Ниже");
        Button remove = new Button(this);
        remove.setText("Удалить");
        orderButtons.addView(moveUp, new LinearLayout.LayoutParams(0, -2, 1));
        orderButtons.addView(moveDown, new LinearLayout.LayoutParams(0, -2, 1));
        orderButtons.addView(remove, new LinearLayout.LayoutParams(0, -2, 1));
        pointEditor.addView(orderButtons);
        placeSearch = new EditText(this);
        placeSearch.setHint("Найти место для добавления");
        placeSearch.setSingleLine(true);
        pointEditor.addView(placeSearch);
        findPlaceButton = new Button(this);
        findPlaceButton.setText("Найти в 2ГИС");
        pointEditor.addView(findPlaceButton);
        foundPlaceSpinner = new Spinner(this);
        pointEditor.addView(foundPlaceSpinner);
        addPlaceButton = new Button(this);
        addPlaceButton.setText("Добавить выбранное место");
        addPlaceButton.setEnabled(false);
        pointEditor.addView(addPlaceButton);
        pendingPoints = new TextView(this);
        pointEditor.addView(pendingPoints);
        applyPointsButton = new Button(this);
        applyPointsButton.setText("Применить изменения точек");
        pointEditor.addView(applyPointsButton);
        editorStatus = new TextView(this);
        pointEditor.addView(editorStatus);
        content.addView(pointEditor);
        UiKit.hidden(editPointsButton, startWalkButton, mapButton, resetRouteButton);

        LinearLayout navigation = new LinearLayout(this);
        navigation.setGravity(Gravity.CENTER);
        navigation.setElevation(UiKit.dp(this, 8));
        navigation.setPadding(p, UiKit.dp(this, 3), p, UiKit.dp(this, 3));
        navigation.setBackground(UiKit.bordered(0xFFFFFFFF, 0xFFE6EAE7, 0, this));
        Button homeTab = navigationTab("Главная", UiKit.GREEN);
        homeTab.setCompoundDrawablesWithIntrinsicBounds(0, R.drawable.ic_home, 0, 0);
        Button profileTab = navigationTab("Профиль", UiKit.MUTED);
        profileTab.setCompoundDrawablesWithIntrinsicBounds(0, R.drawable.ic_profile, 0, 0);
        int navigationHeight = UiKit.dp(this, veryCompact ? 56 : 62);
        navigation.addView(homeTab, new LinearLayout.LayoutParams(0, navigationHeight, 1));
        navigation.addView(profileTab, new LinearLayout.LayoutParams(0, navigationHeight, 1));
        column.addView(navigation);
        setContentView(column);
        View windowRoot = getWindow().getDecorView();
        ViewCompat.setOnApplyWindowInsetsListener(windowRoot, (view, insets) -> {
            boolean keyboardVisible = insets.getInsets(
                    WindowInsetsCompat.Type.ime()).bottom > 0;
            int navigationVisibility = keyboardVisible ? View.GONE : View.VISIBLE;
            if (navigation.getVisibility() != navigationVisibility) {
                navigation.setVisibility(navigationVisibility);
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(windowRoot);

        if (savedInstanceState != null) {
            nizhnyCustomWalkMode = savedInstanceState.getBoolean("nizhnyCustomWalkMode", false);
            query.setText(savedInstanceState.getString("query", ""));
            result.setText(savedInstanceState.getString("result", ""));
            retryAllowedAtMillis = savedInstanceState.getLong("retryAllowedAtMillis", 0);
            if (savedInstanceState.containsKey("startLat")) {
                startLat = savedInstanceState.getDouble("startLat");
                startLon = savedInstanceState.getDouble("startLon");
                startAccuracyMeters = savedInstanceState.getDouble("startAccuracyMeters", 100.0);
                startMeasuredAtMillis = savedInstanceState.getLong("startMeasuredAtMillis", 0L);
                String restoredCityId = cityIdForLocation(startLat, startLon);
                if (restoredCityId != null) {
                    city.setSelection(cityPosition(restoredCityId));
                    if (currentStartLocationIsUsable()) showLocation(restoredCityId);
                    else locationStatus.setText("Сохранённая геопозиция устарела. Обновляем координаты…");
                } else {
                    clearLocationToUnknown();
                }
            }
        }
        // A Bundle is only a visual Activity snapshot. It can survive a
        // process death or even be restored after the user has finished a
        // walk, so it must never revive a route as READY. The preferences are
        // the sole durable source of route lifecycle state.
        restoreRouteState();
        restoreCitySelection(savedInstanceState);
        editPointsButton.setEnabled(routeId != null && !currentRouteHasGroups());
        startWalkButton.setEnabled(routeId != null);
        mapButton.setEnabled(routeId != null);
        submit.setOnClickListener(view -> generate());
        returnToRouteButton.setOnClickListener(view -> returnToCurrentRoute());
        routeCard.setOnClickListener(view -> returnToCurrentRoute());
        routeControlButton.setOnClickListener(view -> showRouteControlMenu());
        locationButton.setOnClickListener(view -> toggleLocation());
        city.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view,
                                                  int position, long id) {
                updateCityArrow();
                if (cityTouchInProgress) {
                    citySelectedManually = position != 0;
                    cityTouchInProgress = false;
                    persistPreferredCity();
                }
                String selected = selectedCityId();
                if (selected != null && startLat != null && startLon != null
                        && !locationMatchesCity(selected, startLat, startLon)) {
                    clearCoordinatesKeepingCity();
                    showManualCity(selected);
                } else if (selected != null && !locationResolved && startLat == null) {
                    showManualCity(selected);
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        updateCityArrow();
        mapButton.setOnClickListener(view -> openMap());
        startWalkButton.setOnClickListener(view -> startWalkOrContinue());
        resetRouteButton.setOnClickListener(view -> confirmRouteReset());
        editPointsButton.setOnClickListener(view -> loadPointEditor());
        moveUp.setOnClickListener(view -> moveSelectedPoint(-1));
        moveDown.setOnClickListener(view -> moveSelectedPoint(1));
        remove.setOnClickListener(view -> removeSelectedPoint());
        findPlaceButton.setOnClickListener(view -> searchPlaces());
        addPlaceButton.setOnClickListener(view -> addSelectedPlace());
        applyPointsButton.setOnClickListener(view -> applyPointChanges());
        applyCooldown();
        updateQueryEditActions();
        refreshHomeRouteCard();
        refreshGuestHistory();
        showLocationRebuildIfNeeded();
        beginAutomaticLocationDetection();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            View focused = getCurrentFocus();
            if (focused instanceof EditText) {
                int[] location = new int[2];
                focused.getLocationOnScreen(location);
                float x = event.getRawX();
                float y = event.getRawY();
                boolean outside = x < location[0] || x > location[0] + focused.getWidth()
                        || y < location[1] || y > location[1] + focused.getHeight();
                if (outside) {
                    focused.clearFocus();
                    InputMethodManager keyboard = (InputMethodManager)
                            getSystemService(INPUT_METHOD_SERVICE);
                    if (keyboard != null) {
                        keyboard.hideSoftInputFromWindow(focused.getWindowToken(), 0);
                    }
                }
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private void toggleCityMenu() {
        if (cityMenu != null && cityMenu.isShowing()) {
            cityMenu.dismiss();
            return;
        }
        showCityMenu();
    }

    private void showCityMenu() {
        if (cityPicker == null || city == null || cityPicker.getWindowToken() == null) return;
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 6),
                UiKit.dp(this, 6), UiKit.dp(this, 6));
        rows.setBackground(UiKit.rounded(0xFFFFFFFF, 20, this));
        int selectedPosition = city.getSelectedItemPosition();
        for (int position = 0; position < CITY_LABELS.length; position++) {
            final int cityPosition = position;
            boolean selected = position == selectedPosition;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 10), 0);
            row.setBackground(selected
                    ? UiKit.rounded(0xFFE8F8ED, 14, this)
                    : new ColorDrawable(Color.TRANSPARENT));
            row.setContentDescription(CITY_LABELS[position]
                    + (selected ? ", выбрано" : ""));

            TextView label = UiKit.label(this, CITY_LABELS[position], 15, UiKit.TEXT);
            label.setGravity(Gravity.CENTER_VERTICAL);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(label, new LinearLayout.LayoutParams(0, -1, 1f));

            TextView check = UiKit.label(this, selected ? "✓" : "", 24, UiKit.GREEN);
            check.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            check.setGravity(Gravity.CENTER);
            check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(check, new LinearLayout.LayoutParams(
                    UiKit.dp(this, 34), -1));
            row.setOnClickListener(view -> {
                if (city.getSelectedItemPosition() != cityPosition) {
                    cityTouchInProgress = true;
                    city.setSelection(cityPosition);
                } else {
                    citySelectedManually = cityPosition != 0;
                    persistPreferredCity();
                }
                if (cityMenu != null) cityMenu.dismiss();
            });
            rows.addView(row, new LinearLayout.LayoutParams(-1, UiKit.dp(this, 52)));
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(rows, new ScrollView.LayoutParams(-1, -2));
        int availableWidth = getResources().getDisplayMetrics().widthPixels - UiKit.dp(this, 24);
        int popupWidth = Math.min(UiKit.dp(this, 360), availableWidth);
        int[] pickerLocation = new int[2];
        cityPicker.getLocationOnScreen(pickerLocation);
        int availableHeight = getResources().getDisplayMetrics().heightPixels
                - pickerLocation[1] - cityPicker.getHeight() - UiKit.dp(this, 24);
        int desiredHeight = UiKit.dp(this, CITY_LABELS.length * 52 + 12);
        int popupHeight = Math.max(UiKit.dp(this, 156),
                Math.min(desiredHeight, availableHeight));
        cityMenu = new PopupWindow(scroll, popupWidth, popupHeight, true);
        cityMenu.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        cityMenu.setOutsideTouchable(true);
        cityMenu.setClippingEnabled(true);
        cityMenu.setElevation(UiKit.dp(this, 10));
        cityMenu.setOnDismissListener(() -> {
            cityMenu = null;
            cityArrow.setText("⌄");
        });
        cityArrow.setText("⌃");
        cityMenu.showAsDropDown(cityPicker, 0, UiKit.dp(this, 8));
    }

    private Button addFilterButton(LinearLayout parent, String text, int accent) {
        Button chip = UiKit.button(this, text, UiKit.SOFT, UiKit.TEXT);
        chip.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        chip.setTextSize(14);
        chip.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        chip.setCompoundDrawablePadding(UiKit.dp(this, 7));
        chip.setMinHeight(0);
        chip.setMinWidth(0);
        chip.setElevation(0f);
        chip.setStateListAnimator(null);
        chip.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8), UiKit.dp(this, 8), UiKit.dp(this, 8));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1f);
        params.rightMargin = UiKit.dp(this, 7);
        parent.addView(chip, params);
        chip.setOnClickListener(view -> {
            if (chip == durationFilterButton) filterTwoHours = !filterTwoHours;
            else if (chip == childrenFilterButton) filterChildren = !filterChildren;
            else if (chip == foodFilterButton) filterFood = !filterFood;
            else if (chip == unusualFilterButton) filterUnusual = !filterUnusual;
            quickFiltersDirty = true;
            refreshFilterUi();
        });
        chip.setTag(accent);
        return chip;
    }

    private void refreshFilterUi() {
        setFilterAppearance(durationFilterButton, filterTwoHours);
        setFilterAppearance(childrenFilterButton, filterChildren);
        setFilterAppearance(foodFilterButton, filterFood);
        setFilterAppearance(unusualFilterButton, filterUnusual);
        selectedFilters.removeAllViews();
        addSelectedFilterChip("◷ На 2 часа", filterTwoHours, () -> filterTwoHours = false, UiKit.GREEN);
        addSelectedFilterChip("♟ С детьми", filterChildren, () -> filterChildren = false, UiKit.GREEN);
        addSelectedFilterChip("⚑ Хочу поесть", filterFood, () -> filterFood = false, 0xFFFF8A22);
        addSelectedFilterChip("★ Необычные места", filterUnusual, () -> filterUnusual = false, UiKit.GREEN);
        // The large cards themselves expose combined active states; duplicate chips would
        // add visual noise above the custom-walk card.
        selectedFilters.setVisibility(View.GONE);
    }

    private void setFilterAppearance(Button button, boolean selected) {
        if (button == null) return;
        int accent = (Integer) button.getTag();
        String label;
        if (button == durationFilterButton) {
            label = "На 2 часа";
        } else if (button == childrenFilterButton) {
            label = "С детьми";
        } else if (button == foodFilterButton) {
            label = "Хочу поесть";
        } else {
            label = "Необычные места";
        }
        button.setTextColor(UiKit.TEXT);
        button.setText(selected ? label + "  ✓" : label);
        button.setBackground(selected
                ? UiKit.bordered(0xFFE7F8EC, accent, 18, this)
                : UiKit.gradient(new int[]{0xFFF1FBF5, 0xFFE9F7EC}, 18, this));
    }

    private void addSelectedFilterChip(String text, boolean selected, Runnable remove, int accent) {
        if (!selected) return;
        Button chip = UiKit.button(this, text + "  ×", 0xFFFFFFFF, accent);
        chip.setTextSize(13); chip.setAllCaps(false); chip.setMinWidth(0); chip.setMinHeight(0);
        chip.setPadding(UiKit.dp(this, 10), 0, UiKit.dp(this, 10), 0);
        chip.setBackground(UiKit.bordered(0xFFFFFFFF, accent, 14, this));
        chip.setOnClickListener(view -> {
            remove.run();
            quickFiltersDirty = true;
            refreshFilterUi();
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, UiKit.dp(this, 32));
        params.rightMargin = UiKit.dp(this, 6); selectedFilters.addView(chip, params);
    }

    private JSONObject selectedFiltersJson() {
        JSONObject filters = new JSONObject();
        try {
            if (filterTwoHours) filters.put("durationMinutes", 120);
            if (filterChildren) filters.put("withChildren", true);
            if (filterFood) filters.put("includeFood", true);
            if (filterUnusual) filters.put("unusualPlaces", true);
        } catch (Exception ignored) { }
        return filters;
    }

    private Button navigationTab(String text, int color) {
        Button tab = new Button(this);
        tab.setText(text);
        tab.setTextColor(color);
        tab.setTextSize(12);
        tab.setAllCaps(false);
        tab.setGravity(Gravity.CENTER);
        tab.setPadding(0, 0, 0, 0);
        tab.setMinHeight(0);
        tab.setMinWidth(0);
        tab.setBackgroundColor(0x00000000);
        return tab;
    }

    private void generate() {
        String text = query.getText().toString().trim();
        if (text.length() < 3 || text.length() > 1000) {
            query.setError("Введите от 3 до 1000 символов");
            return;
        }
        if (requestInFlight) return;
        if (routeId != null && !walkStateVerified) {
            result.setText("Проверяем состояние сохранённой прогулки. Повторите создание маршрута после синхронизации.");
            syncWalkStateFromBackend();
            return;
        }
        if (isActiveWalkStatus(currentWalkStatus)) {
            result.setText("Сначала завершите или поставьте на паузу текущую прогулку.");
            return;
        }
        String savedQuery = getPreferences(MODE_PRIVATE).getString("routeQuery", "").trim();
        if (routeId != null && !routeFinished && !text.equals(savedQuery)) {
            new AlertDialog.Builder(this).setTitle("Сбросить текущий маршрут?")
                    .setMessage("Построение нового маршрута закроет текущий.")
                    .setNegativeButton("Нет", (dialog, which) -> query.setText(savedQuery))
                    .setPositiveButton("Да", (dialog, which) -> generateConfirmed(text, true)).show();
            return;
        }
        generateConfirmed(text, false);
    }

    private void generateConfirmed(String text, boolean createNewRoute) {
        if (System.currentTimeMillis() < retryAllowedAtMillis) {
            applyCooldown();
            return;
        }
        // A finished walk is historical data, never the source for a revision,
        // cache restore or active-walk lookup of the next route.
        if (routeFinished) detachFinishedRouteForNewBuild();
        setNetworkBusy(true);
        String cityId = selectedCityId();
        if (cityId == null) {
            setNetworkBusy(false);
            locationStatus.setText("Локация не определена. Выберите доступный город в списке.");
            return;
        }
        if (startLat != null && startLon != null && !locationMatchesCity(cityId, startLat, startLon)) {
            clearCoordinatesKeepingCity();
            locationStatus.setText("Город выбран вручную. Если в пожеланиях нет старта, маршрут начнётся от центра города.");
        }
        Intent chat = new Intent(this, RouteChatActivity.class);
        chat.putExtra(RouteChatActivity.EXTRA_CITY, cityId);
        chat.putExtra(RouteChatActivity.EXTRA_QUERY, text);
        chat.putExtra(RouteChatActivity.EXTRA_SESSION, sessionId());
        boolean editingCurrentRoute = !createNewRoute && routeId != null && !routeFinished
                && cityId.equals(routeCityId);
        if (RouteChatFilters.shouldSend(editingCurrentRoute, quickFiltersDirty)) {
            chat.putExtra(RouteChatActivity.EXTRA_FILTERS_JSON,
                    selectedFiltersJson().toString());
        }
        if (currentStartLocationIsUsable()) {
            chat.putExtra(RouteChatActivity.EXTRA_START_LAT, startLat);
            chat.putExtra(RouteChatActivity.EXTRA_START_LON, startLon);
            chat.putExtra(RouteChatActivity.EXTRA_START_ACCURACY, startAccuracyMeters);
            chat.putExtra(RouteChatActivity.EXTRA_START_MEASURED_AT, startMeasuredAtMillis);
        }
        if (!createNewRoute && routeId != null && !routeFinished && cityId.equals(routeCityId)) {
            chat.putExtra(RouteChatActivity.EXTRA_ROUTE_ID, routeId);
            chat.putExtra(RouteChatActivity.EXTRA_ROUTE_VERSION, routeVersion);
        }
        startActivityForResult(chat, ROUTE_CHAT_REQUEST);
        if (!isFinishing()) return;

        boolean revise = routeId != null && !routeFinished && cityId.equals(routeCityId)
                && !routeLocationDirty;
        String previous = lastSuccessfulResult;
        final String activeWalkBeforeChange = activeWalkIdForCurrentRoute();
        result.setText(revise ? "Пересчитываем маршрут…" : "Разбираем пожелания и строим маршрут…");
        final String owner = sessionId();
        network.execute(() -> {
            ApiClient.Result response;
            try {
                response = revise
                        ? ApiClient.reviseRoute(routeId, routeVersion, cityId, text, owner,
                                startLat, startLon, startAccuracyMeters, selectedFiltersJson())
                        : ApiClient.createRoute(cityId, text, owner, startLat, startLon,
                                startAccuracyMeters, selectedFiltersJson());
            } catch (Exception exception) {
                String debugAddress = BuildConfig.DEBUG
                        ? "\nАдрес в APK: " + BackendConfig.baseUrl()
                        + "\nОшибка: " + BackendConfig.failureSummary(exception) : "";
                response = new ApiClient.Result(false,
                        "Нет ответа от backend. Проверьте адрес сервера и доступность сети."
                                + debugAddress, null, 0);
            }
            if (response.success && activeWalkBeforeChange != null) {
                try {
                    ApiClient.walkAction(activeWalkBeforeChange, owner, "STOP");
                } catch (Exception ignored) { }
            }
            ApiClient.Result finalResponse = response;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (finalResponse.success) {
                    retryAllowedAtMillis = 0;
                    routeId = finalResponse.routeId;
                    routeLifecycleGeneration++;
                    routeVersion = finalResponse.routeVersion;
                    routeCityId = cityId;
                    routeFinished = false;
                    currentWalkStatus = null;
                    walkStateVerified = true;
                    walkStateError = null;
                    routeLocationDirty = false;
                    lastSuccessfulResult = finalResponse.message;
                    result.setText(finalResponse.message);
                    queryEditMode = false;
                    persistQueryEditMode();
                    updateQueryEditActions();
                    if (activeWalkBeforeChange != null) clearActiveWalkState();
                    submit.setText(SUBMIT_LABEL);
                    startWalkButton.setEnabled(true);
                    mapButton.setEnabled(true);
                    currentPoints.clear();
                    currentPoints.addAll(finalResponse.points);
                    routeSnapshot = ApiClient.routeSnapshot(finalResponse);
                    editPointsButton.setEnabled(!currentRouteHasGroups());
                    pointEditor.setVisibility(View.GONE);
                    persistRouteState(text);
                    openMap();
                } else if (previous != null) {
                    result.setText(previous + "\n\nИзменение не применено: " + finalResponse.message);
                } else {
                    result.setText(finalResponse.message);
                }
                finishNetwork(finalResponse.retryAfterSeconds);
            });
        });
    }

    private String sessionId() {
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        String value = preferences.getString("deviceSessionId", null);
        if (value == null) {
            value = UUID.randomUUID().toString();
            preferences.edit().putString("deviceSessionId", value).apply();
        }
        return value;
    }

    private void loadPointEditor() {
        if (requestInFlight || routeId == null) return;
        if (currentRouteHasGroups()) {
            Toast.makeText(this,
                    "Изменение точек маршрутной группы пока недоступно.", Toast.LENGTH_LONG).show();
            return;
        }
        pointEditor.setVisibility(View.VISIBLE);
        editorStatus.setText("Загружаем актуальную версию маршрута…");
        setNetworkBusy(true);
        final String requestedRouteId = routeId;
        final String requestedCityId = routeCityId;
        final String currentQuery = query.getText().toString().trim();
        final String owner = sessionId();
        network.execute(() -> {
            ApiClient.Result response;
            try {
                response = ApiClient.getRoute(requestedRouteId, requestedCityId, owner);
                if (!response.success && "NOT_FOUND".equals(response.errorCode)) {
                    ApiClient.Result recreated = ApiClient.createRoute(
                            requestedCityId, currentQuery, owner, startLat, startLon,
                            startAccuracyMeters);
                    if (recreated.success) {
                        response = new ApiClient.Result(true,
                                "Старый маршрут отсутствовал на сервере — построен новый.\n\n" +
                                        recreated.message,
                                recreated.routeId, recreated.routeVersion, 0, null,
                                recreated.points, recreated.path);
                        response.legGeometries = recreated.legGeometries;
                        response.routeGroupsEnabled = recreated.routeGroupsEnabled;
                        response.routeGroups = recreated.routeGroups;
                    } else {
                        response = recreated;
                    }
                }
            } catch (Exception exception) {
                response = new ApiClient.Result(false,
                        "Не удалось загрузить маршрут с backend.", null, 0);
            }
            ApiClient.Result finalResponse = response;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (finalResponse.success) {
                    routeId = finalResponse.routeId;
                    routeLifecycleGeneration++;
                    routeVersion = finalResponse.routeVersion;
                    currentPoints.clear();
                    currentPoints.addAll(finalResponse.points);
                    lastSuccessfulResult = finalResponse.message;
                    result.setText(finalResponse.message);
                    refreshPointEditor();
                    editorStatus.setText("Меняйте список, затем примените всё одной кнопкой.");
                    persistRouteState(currentQuery);
                } else {
                    editorStatus.setText(finalResponse.message);
                }
                finishNetwork(finalResponse.retryAfterSeconds);
            });
        });
    }

    private void searchPlaces() {
        String text = placeSearch.getText().toString().trim();
        if (text.length() < 2 || text.length() > 120) {
            placeSearch.setError("Введите от 2 до 120 символов");
            return;
        }
        if (requestInFlight || routeId == null) return;
        setNetworkBusy(true);
        editorStatus.setText("Ищем реальные места в 2ГИС…");
        final String requestedCityId = routeCityId;
        final String owner = sessionId();
        network.execute(() -> {
            ApiClient.SearchResult response;
            try {
                response = ApiClient.searchPlaces(requestedCityId, text, owner);
            } catch (Exception exception) {
                response = new ApiClient.SearchResult(false,
                        "Не удалось выполнить поиск мест.", 0, Collections.emptyList());
            }
            ApiClient.SearchResult finalResponse = response;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                foundPlaces.clear();
                foundPlaces.addAll(finalResponse.items);
                foundPlaceSpinner.setAdapter(new ArrayAdapter<>(this,
                        android.R.layout.simple_spinner_dropdown_item, foundPlaces));
                addPlaceButton.setEnabled(finalResponse.success && !foundPlaces.isEmpty());
                editorStatus.setText(finalResponse.message);
                finishNetwork(finalResponse.retryAfterSeconds);
            });
        });
    }

    private void addSelectedPlace() {
        int position = foundPlaceSpinner.getSelectedItemPosition();
        if (position < 0 || position >= foundPlaces.size()) return;
        ApiClient.PlaceOption selected = foundPlaces.get(position);
        for (ApiClient.PlaceOption point : currentPoints) {
            if (point.placeId.equals(selected.placeId)) {
                editorStatus.setText("Эта точка уже есть в маршруте.");
                return;
            }
        }
        if (currentPoints.size() >= 8) {
            editorStatus.setText("В маршруте может быть не больше восьми точек.");
            return;
        }
        currentPoints.add(selected);
        refreshPointEditor();
        routePointSpinner.setSelection(currentPoints.size() - 1);
        editorStatus.setText("Точка добавлена в черновик. Нажмите «Применить изменения точек».");
    }

    private void removeSelectedPoint() {
        int position = routePointSpinner.getSelectedItemPosition();
        if (position < 0 || position >= currentPoints.size()) return;
        if (currentPoints.size() == 1) {
            editorStatus.setText("Нельзя удалить единственную точку маршрута.");
            return;
        }
        currentPoints.remove(position);
        refreshPointEditor();
        routePointSpinner.setSelection(Math.min(position, currentPoints.size() - 1));
        editorStatus.setText("Точка удалена из черновика. Изменения ещё не отправлены.");
    }

    private void moveSelectedPoint(int direction) {
        int position = routePointSpinner.getSelectedItemPosition();
        int target = position + direction;
        if (position < 0 || target < 0 || target >= currentPoints.size()) return;
        Collections.swap(currentPoints, position, target);
        refreshPointEditor();
        routePointSpinner.setSelection(target);
        editorStatus.setText("Порядок изменён в черновике. Изменения ещё не отправлены.");
    }

    private void refreshPointEditor() {
        routePointSpinner.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, currentPoints));
        StringBuilder text = new StringBuilder("Новый порядок:");
        for (int i = 0; i < currentPoints.size(); i++) {
            text.append("\n").append(i + 1).append(". ").append(currentPoints.get(i));
        }
        pendingPoints.setText(text.toString());
        applyPointsButton.setEnabled(!currentPoints.isEmpty() && !requestInFlight);
    }

    private void applyPointChanges() {
        applyPointChanges(false);
    }

    private void applyPointChanges(boolean allowDurationOverrun) {
        if (requestInFlight || routeId == null || currentPoints.isEmpty()) return;
        final List<ApiClient.PlaceOption> requestedPoints = new ArrayList<>(currentPoints);
        final String requestedRouteId = routeId;
        final int requestedVersion = routeVersion;
        final String requestedCityId = routeCityId;
        final String owner = sessionId();
        final String previous = lastSuccessfulResult;
        setNetworkBusy(true);
        editorStatus.setText("Проверяем точки и пересчитываем все переходы…");
        network.execute(() -> {
            ApiClient.Result response;
            boolean refreshedAfterConflict = false;
            try {
                response = ApiClient.revisePoints(requestedRouteId, requestedVersion,
                        requestedCityId, requestedPoints, owner, allowDurationOverrun);
                if (!response.success && "VERSION_CONFLICT".equals(response.errorCode)) {
                    ApiClient.Result latest = ApiClient.getRoute(requestedRouteId,
                            requestedCityId, owner);
                    if (latest.success) {
                        response = latest;
                        refreshedAfterConflict = true;
                    }
                }
            } catch (Exception exception) {
                response = new ApiClient.Result(false,
                        "Нет ответа от backend. Текущий маршрут не изменён.", null, 0);
            }
            ApiClient.Result finalResponse = response;
            boolean finalRefreshedAfterConflict = refreshedAfterConflict;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (finalResponse.success) {
                    routeId = finalResponse.routeId;
                    routeLifecycleGeneration++;
                    routeVersion = finalResponse.routeVersion;
                    currentPoints.clear();
                    currentPoints.addAll(finalResponse.points);
                    lastSuccessfulResult = finalResponse.message;
                    result.setText(finalResponse.message);
                    if (finalRefreshedAfterConflict) {
                        refreshPointEditor();
                        editorStatus.setText(
                                "Маршрут уже изменился. Загружена актуальная версия — повторите правки.");
                    } else {
                        pointEditor.setVisibility(View.GONE);
                        foundPlaces.clear();
                        placeSearch.setText("");
                    }
                    persistRouteState(query.getText().toString().trim());
                    if (!finalRefreshedAfterConflict) openMap();
                } else if ("TIME_BUDGET_CONFIRMATION_REQUIRED".equals(finalResponse.errorCode)) {
                    finishNetwork(finalResponse.retryAfterSeconds);
                    showDurationOverrunConfirmation(finalResponse);
                    return;
                } else {
                    result.setText(previous + "\n\nИзменение точек не применено: " +
                            finalResponse.message);
                    editorStatus.setText("Исходный маршрут сохранён без изменений.");
                }
                finishNetwork(finalResponse.retryAfterSeconds);
            });
        });
    }

    private void setNetworkBusy(boolean busy) {
        requestInFlight = busy;
        submit.setEnabled(!busy);
        returnToRouteButton.setEnabled(!busy);
        if (routeControlButton != null) routeControlButton.setEnabled(!busy);
        editPointsButton.setEnabled(!busy && routeId != null && !currentRouteHasGroups());
        startWalkButton.setEnabled(!busy && routeId != null);
        mapButton.setEnabled(!busy && routeId != null);
        resetRouteButton.setEnabled(!busy && routeId != null);
        findPlaceButton.setEnabled(!busy);
        addPlaceButton.setEnabled(!busy && !foundPlaces.isEmpty());
        applyPointsButton.setEnabled(!busy && !currentPoints.isEmpty());
    }

    private void finishNetwork(int retryAfterSeconds) {
        if (retryAfterSeconds > 0) {
            retryAllowedAtMillis = System.currentTimeMillis() + retryAfterSeconds * 1000L;
        }
        setNetworkBusy(false);
        applyCooldown();
    }

    private void applyCooldown() {
        long remaining = retryAllowedAtMillis - System.currentTimeMillis();
        if (remaining <= 0) {
            if (!requestInFlight) {
                submit.setEnabled(true);
                returnToRouteButton.setEnabled(true);
                editPointsButton.setEnabled(routeId != null && !currentRouteHasGroups());
                startWalkButton.setEnabled(routeId != null);
                mapButton.setEnabled(routeId != null);
                resetRouteButton.setEnabled(routeId != null);
                findPlaceButton.setEnabled(true);
                addPlaceButton.setEnabled(!foundPlaces.isEmpty());
                applyPointsButton.setEnabled(!currentPoints.isEmpty());
            }
            return;
        }
        submit.setEnabled(false);
        returnToRouteButton.setEnabled(false);
        editPointsButton.setEnabled(false);
        startWalkButton.setEnabled(false);
        mapButton.setEnabled(false);
        resetRouteButton.setEnabled(false);
        findPlaceButton.setEnabled(false);
        addPlaceButton.setEnabled(false);
        applyPointsButton.setEnabled(false);
        submit.postDelayed(() -> {
            if (!isFinishing() && !isDestroyed() && !requestInFlight) applyCooldown();
        }, remaining + 100);
    }

    private void persistRouteState(String queryText) {
        SharedPreferences.Editor editor = getPreferences(MODE_PRIVATE).edit()
                .putString("routeId", routeId)
                .putInt("routeVersion", routeVersion)
                .putString("routeCityId", routeCityId)
                .putString("lastSuccessfulResult", lastSuccessfulResult)
                .putString("routeQuery", queryText).putString("routeSnapshot", routeSnapshot)
                .putBoolean("routeFinished", routeFinished)
                .putString("walkStatus", currentWalkStatus);
        editor.remove("startLatBits").remove("startLonBits").remove("startAccuracyBits");
        editor.putBoolean("routeLocationDirty", routeLocationDirty)
                .remove("routeStartLatBits").remove("routeStartLonBits");
        // Route lifecycle must survive an abrupt process death. In particular,
        // losing routeFinished while keeping routeId revives a history item as
        // a READY route on the next launch.
        editor.commit();
    }

    private void restoreRouteState() {
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        routeId = preferences.getString("routeId", null);
        routeVersion = preferences.getInt("routeVersion", 0);
        routeCityId = preferences.getString("routeCityId", null);
        lastSuccessfulResult = preferences.getString("lastSuccessfulResult", null);
        routeSnapshot = preferences.getString("routeSnapshot", null);
        routeFinished = preferences.getBoolean("routeFinished", false);
        currentWalkStatus = preferences.getString("walkStatus", null);
        // Do not trust the persisted terminal marker after a crash.  It is
        // useful only as a hint; onResume will reconcile it with the backend.
        walkStateVerified = routeId == null;
        walkStateError = null;
        preferences.edit().remove("startLatBits").remove("startLonBits")
                .remove("startAccuracyBits").apply();
        routeLocationDirty = preferences.getBoolean("routeLocationDirty", false);
        queryEditMode = preferences.getBoolean("queryEditMode", false);
        if (routeId == null || routeVersion < 1 || routeCityId == null || lastSuccessfulResult == null) {
            routeId = null;
            routeVersion = 0;
            routeCityId = null;
            lastSuccessfulResult = null;
            routeSnapshot = null;
            routeFinished = false;
            currentWalkStatus = null;
            walkStateVerified = true;
            routeLocationDirty = false;
            return;
        }
        city.setSelection(0);
        query.setText(preferences.getString("routeQuery", ""));
        result.setText(lastSuccessfulResult);
        submit.setText(SUBMIT_LABEL);
    }

    private void markCurrentRouteFinished(String walkStatus) {
        if (routeId == null) return;
        routeFinished = true;
        currentWalkStatus = "STOPPED".equals(walkStatus) ? "STOPPED" : "COMPLETED";
        walkStateVerified = true;
        walkStateError = null;
        getSharedPreferences(ROUTE_LIFECYCLE_PREFERENCES, MODE_PRIVATE).edit()
                .putString(FINISHED_ROUTE_ID, routeId).commit();
        persistRouteState(query.getText().toString().trim());
        clearActiveWalkState();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("city", city.getSelectedItemPosition());
        out.putBoolean("citySelectedManually", citySelectedManually);
        out.putString("query", query.getText().toString());
        out.putString("result", result.getText().toString());
        out.putString("routeId", routeId);
        out.putInt("routeVersion", routeVersion);
        out.putString("routeCityId", routeCityId);
        out.putString("lastSuccessfulResult", lastSuccessfulResult);
        out.putString("routeSnapshot", routeSnapshot);
        out.putBoolean("routeFinished", routeFinished);
        out.putLong("retryAllowedAtMillis", retryAllowedAtMillis);
        if (startLat != null && startLon != null) {
            out.putDouble("startLat", startLat);
            out.putDouble("startLon", startLon);
            out.putDouble("startAccuracyMeters",
                    startAccuracyMeters == null ? 100.0 : startAccuracyMeters);
            out.putLong("startMeasuredAtMillis", startMeasuredAtMillis);
        }
        out.putBoolean("routeLocationDirty", routeLocationDirty);
        out.putBoolean("queryEditMode", queryEditMode);
        out.putBoolean("nizhnyCustomWalkMode", nizhnyCustomWalkMode);
        super.onSaveInstanceState(out);
    }

    private void toggleLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) !=
                PackageManager.PERMISSION_GRANTED &&
                checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) !=
                        PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION_PERMISSION_REQUEST);
            return;
        }
        requestCurrentLocation();
    }

    private void beginAutomaticLocationDetection() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
                        PackageManager.PERMISSION_GRANTED) {
            requestCurrentLocation();
        } else {
            if (!citySelectedManually) city.setSelection(0);
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION_PERMISSION_REQUEST);
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                                     int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != LOCATION_PERMISSION_REQUEST) return;
        boolean granted = false;
        for (int result : grantResults) granted |= result == PackageManager.PERMISSION_GRANTED;
        if (granted) requestCurrentLocation();
        else {
            if (!citySelectedManually) city.setSelection(0);
            if (citySelectedManually && selectedCityId() != null) {
                showManualCity(selectedCityId());
            } else {
                locationStatus.setText("Локация не определена. Выберите доступный город вручную.");
            }
        }
    }

    private void requestCurrentLocation() {
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        boolean gpsEnabled = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER);
        boolean networkEnabled = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        if (!gpsEnabled && !networkEnabled) {
            if (citySelectedManually && selectedCityId() != null) {
                clearCoordinatesKeepingCity();
                showManualCity(selectedCityId());
            } else {
                clearLocationToUnknown();
                locationStatus.setText("Геопозиция выключена. Включите её или выберите город вручную.");
            }
            return;
        }
        locationResolved = false;
        locationButton.setEnabled(false);
        locationStatus.setText("Определяем город и уточняем текущую позицию…");
        if (locationTimeout != null) {
            uiHandler.removeCallbacks(locationTimeout);
            locationTimeout = null;
        }
        if (locationListener != null) {
            try { locationManager.removeUpdates(locationListener); } catch (SecurityException ignored) { }
            locationListener = null;
        }
        Location cached = bestLastKnownLocation(gpsEnabled, networkEnabled);
        if (cached != null) {
            String cachedCity = cityIdForLocation(cached.getLatitude(), cached.getLongitude());
            if (cachedCity != null) {
                if (!citySelectedManually) {
                    city.setSelection(cityPosition(cachedCity));
                    locationStatus.setText("Определён город: " + cityName(cachedCity) +
                            ". Уточняем свежие координаты…");
                }
            }
        }
        locationListener = new LocationListener() {
            @Override public void onLocationChanged(Location location) {
                acceptLocation(location);
            }
            @Override public void onProviderDisabled(String providerName) { }
            @Override public void onProviderEnabled(String providerName) { }
            @Override public void onStatusChanged(String providerName, int status, Bundle extras) { }
        };
        try {
            int requestedProviders = 0;
            String provider = gpsEnabled ? LocationManager.GPS_PROVIDER
                    : LocationManager.NETWORK_PROVIDER;
            if (claimGeoAttempt()) {
                locationManager.requestSingleUpdate(provider, locationListener,
                        Looper.getMainLooper());
                requestedProviders = 1;
            }
            if (requestedProviders == 0) {
                locationListener = null;
                locationButton.setEnabled(true);
                locationStatus.setText("Геопозиция запрашивается не чаще двух раз в минуту. "
                        + "Повторите через " + geoRetryAfterSeconds() + " сек.");
                return;
            }
            locationTimeout = () -> {
                if (locationListener == null) {
                    locationTimeout = null;
                    return;
                }
                try { locationManager.removeUpdates(locationListener); }
                catch (SecurityException ignored) { }
                locationListener = null;
                locationTimeout = null;
                locationButton.setEnabled(true);
                if (!locationResolved && selectedCityId() == null) {
                    locationStatus.setText("Локация не определена. Выберите доступный город вручную.");
                } else if (!locationResolved) {
                    locationStatus.setText("Город определён по последней позиции. " +
                            "Если в пожеланиях нет старта, маршрут начнётся от центра города.");
                }
            };
            uiHandler.postDelayed(locationTimeout, 20_000L);
        } catch (SecurityException error) {
            if (locationManager != null && locationListener != null) {
                try { locationManager.removeUpdates(locationListener); }
                catch (SecurityException ignored) { }
                locationListener = null;
            }
            locationButton.setEnabled(true);
            if (citySelectedManually && selectedCityId() != null) {
                clearCoordinatesKeepingCity();
                showManualCity(selectedCityId());
            } else {
                clearLocationToUnknown();
                locationStatus.setText("Нет разрешения на геопозицию. Выберите город вручную.");
            }
        }
    }

    private boolean claimGeoAttempt() {
        long now = System.currentTimeMillis();
        SharedPreferences throttle = getSharedPreferences("geo_attempt_throttle", MODE_PRIVATE);
        long previous = throttle.getLong("previous", 0L);
        long latest = throttle.getLong("latest", 0L);
        long cutoff = now - GEO_ATTEMPT_WINDOW_MILLIS;
        if (previous > now || latest > now) {
            previous = 0L;
            latest = 0L;
        }
        if (previous > cutoff) return false;
        if (latest > cutoff) {
            previous = latest;
            latest = now;
        } else {
            previous = 0L;
            latest = now;
        }
        throttle.edit().putLong("previous", previous).putLong("latest", latest).apply();
        return true;
    }

    private int geoRetryAfterSeconds() {
        long now = System.currentTimeMillis();
        SharedPreferences throttle = getSharedPreferences("geo_attempt_throttle", MODE_PRIVATE);
        long previous = throttle.getLong("previous", 0L);
        if (previous <= 0L || previous > now) return 1;
        return Math.max(1, (int) Math.ceil(
                (previous + GEO_ATTEMPT_WINDOW_MILLIS - now) / 1000.0));
    }

    private Location bestLastKnownLocation(boolean gpsEnabled, boolean networkEnabled) {
        Location best = null;
        try {
            if (gpsEnabled) best = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (networkEnabled) {
                Location networkLocation = locationManager.getLastKnownLocation(
                        LocationManager.NETWORK_PROVIDER);
                if (networkLocation != null && (best == null
                        || networkLocation.getTime() > best.getTime())) best = networkLocation;
            }
            Location passiveLocation = locationManager.getLastKnownLocation(
                    LocationManager.PASSIVE_PROVIDER);
            if (passiveLocation != null && (best == null
                    || passiveLocation.getTime() > best.getTime())) best = passiveLocation;
        } catch (SecurityException ignored) { }
        return best;
    }

    private void acceptLocation(Location location) {
        RouteStartLocation candidate = new RouteStartLocation(location.getLatitude(),
                location.getLongitude(), location.hasAccuracy() ? location.getAccuracy()
                : Double.MAX_VALUE, location.getTime());
        if (!candidate.isFreshAndAccurate(System.currentTimeMillis())) {
            locationStatus.setText("Получена недостаточно точная геопозиция. Нужна точность не хуже 100 м…");
            return;
        }
        String cityId = cityIdForLocation(location.getLatitude(), location.getLongitude());
        if (cityId == null) {
            startLat = null;
            startLon = null;
            startAccuracyMeters = null;
            startMeasuredAtMillis = 0L;
            if (!citySelectedManually) city.setSelection(0);
            locationStatus.setText("Получены координаты вне доступных городов. " +
                    (citySelectedManually ? "Выбранный вручную город сохранён."
                            : "Ожидаем другой источник геопозиции…"));
            return;
        }
        if (locationManager != null && locationListener != null) {
            locationManager.removeUpdates(locationListener);
            locationListener = null;
        }
        if (locationTimeout != null) {
            uiHandler.removeCallbacks(locationTimeout);
            locationTimeout = null;
        }
        if (citySelectedManually && selectedCityId() != null && !selectedCityId().equals(cityId)) {
            clearCoordinatesKeepingCity();
            locationResolved = false;
            locationButton.setEnabled(true);
            showManualCity(selectedCityId());
            return;
        }
        locationResolved = true;
        startLat = location.getLatitude();
        startLon = location.getLongitude();
        startAccuracyMeters = location.hasAccuracy() ? (double) location.getAccuracy() : 100.0;
        startMeasuredAtMillis = location.getTime();
        if (!citySelectedManually) city.setSelection(cityPosition(cityId));
        locationButton.setEnabled(true);
        showLocation(cityId);
        markRouteLocationDirty();
    }

    private void showLocation(String cityId) {
        locationButton.setText("Обновить геопозицию");
        locationStatus.setText(String.format(java.util.Locale.US,
                "Определён город: %s. Геопозиция получена (точность ±%.0f м).",
                cityName(cityId), startAccuracyMeters == null ? 100.0 : startAccuracyMeters));
    }

    private void showManualCity(String cityId) {
        locationStatus.setText("Выбран город: " + cityName(cityId) +
                ". Геопозиция не определена — маршрут начнётся от центра выбранного города.");
    }

    private void clearCoordinatesKeepingCity() {
        startLat = null;
        startLon = null;
        startAccuracyMeters = null;
        startMeasuredAtMillis = 0L;
        locationButton.setText("Обновить геопозицию");
        markRouteLocationDirty();
    }

    private void clearLocationToUnknown() {
        clearCoordinatesKeepingCity();
        city.setSelection(0);
    }

    private void restoreCitySelection(Bundle savedInstanceState) {
        if (savedInstanceState != null) {
            city.setSelection(savedInstanceState.getInt("city"));
            citySelectedManually = savedInstanceState.getBoolean("citySelectedManually", false);
            return;
        }
        String cityId = getPreferences(MODE_PRIVATE).getString(PREFERRED_CITY_ID, null);
        int position = cityPosition(cityId);
        if (position > 0) {
            city.setSelection(position);
            citySelectedManually = true;
        }
    }

    private void persistPreferredCity() {
        SharedPreferences.Editor editor = getPreferences(MODE_PRIVATE).edit();
        String cityId = selectedCityId();
        if (citySelectedManually && cityId != null) {
            editor.putString(PREFERRED_CITY_ID, cityId);
        } else {
            editor.remove(PREFERRED_CITY_ID);
        }
        editor.apply();
    }

    private String selectedCityId() {
        int position = city.getSelectedItemPosition();
        if (position == 1) return "tula";
        if (position == 2) return "vladimir";
        if (position == 3) return "moscow";
        if (position == 4) return "borovsk";
        if (position == 5) return "nizhny_novgorod";
        return null;
    }

    private static int cityPosition(String cityId) {
        if ("tula".equals(cityId)) return 1;
        if ("vladimir".equals(cityId)) return 2;
        if ("moscow".equals(cityId)) return 3;
        if ("borovsk".equals(cityId)) return 4;
        if ("nizhny_novgorod".equals(cityId)) return 5;
        return 0;
    }

    private static String cityName(String cityId) {
        if ("moscow".equals(cityId)) return "Москва";
        if ("vladimir".equals(cityId)) return "Владимир";
        if ("borovsk".equals(cityId)) return "Боровск";
        if ("nizhny_novgorod".equals(cityId)) return "Нижний Новгород";
        return "Тула";
    }

    static String cityIdForLocation(double lat, double lon) {
        if (locationMatchesCity("borovsk", lat, lon)) return "borovsk";
        if (locationMatchesCity("nizhny_novgorod", lat, lon)) return "nizhny_novgorod";
        if (locationMatchesCity("moscow", lat, lon)) return "moscow";
        if (locationMatchesCity("vladimir", lat, lon)) return "vladimir";
        if (locationMatchesCity("tula", lat, lon)) return "tula";
        return null;
    }

    static boolean locationMatchesCity(String cityId, double lat, double lon) {
        double centerLat = 54.1930, centerLon = 37.6178, limitKm = 50.0;
        if ("vladimir".equals(cityId)) { centerLat = 56.1291; centerLon = 40.4075; }
        if ("moscow".equals(cityId)) { centerLat = 55.7558; centerLon = 37.6173; limitKm = 80.0; }
        if ("borovsk".equals(cityId)) { centerLat = 55.2073; centerLon = 36.4833; limitKm = 25.0; }
        if ("nizhny_novgorod".equals(cityId)) { centerLat = 56.3269; centerLon = 44.0059; }
        double latKm = (lat - centerLat) * 111.32;
        double lonKm = (lon - centerLon) * 111.32 * Math.cos(Math.toRadians(centerLat));
        return Math.sqrt(latKm * latKm + lonKm * lonKm) <= limitKm;
    }

    private void updateCityArrow() {
        if (cityArrow == null || city == null || cityPicker == null) return;
        boolean unknown = city.getSelectedItemPosition() == 0;
        cityArrow.setTextColor(UiKit.MUTED);
        cityPicker.setBackground(unknown
                ? UiKit.bordered(0xFFFDF4F4, 0xFFE7A2A2, 24, this)
                : UiKit.rounded(0xF7FFFFFF, 24, this));
        updateHeroBanner(selectedCityId());
        updateCityModeUi();
    }

    private void openNizhnyCustomWalkMode() {
        if (!"nizhny_novgorod".equals(selectedCityId())) return;
        nizhnyCustomWalkMode = true;
        updateCityModeUi();
    }

    private void showNizhnyModeSelection() {
        if (!"nizhny_novgorod".equals(selectedCityId())) return;
        nizhnyCustomWalkMode = false;
        View focused = getCurrentFocus();
        if (focused != null) {
            focused.clearFocus();
            InputMethodManager keyboard = (InputMethodManager)
                    getSystemService(INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(focused.getWindowToken(), 0);
        }
        updateCityModeUi();
    }

    private void updateCityModeUi() {
        if (nizhnyModeSelection == null || customWalkCard == null
                || filtersTitle == null || filters == null) return;
        boolean nizhny = "nizhny_novgorod".equals(selectedCityId());
        if (!nizhny) nizhnyCustomWalkMode = false;
        boolean selectingMode = nizhny && !nizhnyCustomWalkMode;
        nizhnyModeSelection.setVisibility(selectingMode ? View.VISIBLE : View.GONE);
        nizhnyModeBackButton.setVisibility(nizhny && nizhnyCustomWalkMode
                ? View.VISIBLE : View.GONE);
        customWalkCard.setVisibility(selectingMode ? View.GONE : View.VISIBLE);
        filtersTitle.setVisibility(selectingMode ? View.GONE : View.VISIBLE);
        filters.setVisibility(selectingMode ? View.GONE : View.VISIBLE);
        if (result != null) result.setVisibility(selectingMode ? View.GONE : View.VISIBLE);
    }

    @Override public void onBackPressed() {
        if ("nizhny_novgorod".equals(selectedCityId()) && nizhnyCustomWalkMode) {
            showNizhnyModeSelection();
            return;
        }
        super.onBackPressed();
    }

    private void updateHeroBanner(String cityId) {
        if (heroImage == null) return;
        if ("moscow".equals(cityId)) {
            heroImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            heroImage.setImageResource(R.drawable.moscow_hero);
            heroImage.setVisibility(View.VISIBLE);
            return;
        }
        if ("nizhny_novgorod".equals(cityId)) {
            heroImage.setScaleType(ImageView.ScaleType.MATRIX);
            heroImage.setImageResource(R.drawable.nizhny_novgorod_hero);
            heroImage.setVisibility(View.VISIBLE);
            heroImage.post(this::fitNizhnyNovgorodBanner);
            return;
        }
        heroImage.setVisibility(View.GONE);
    }

    private void fitNizhnyNovgorodBanner() {
        if (heroImage == null || !"nizhny_novgorod".equals(selectedCityId())
                || heroImage.getDrawable() == null || heroImage.getWidth() <= 0
                || heroImage.getHeight() <= 0) return;
        int drawableWidth = heroImage.getDrawable().getIntrinsicWidth();
        int drawableHeight = heroImage.getDrawable().getIntrinsicHeight();
        if (drawableWidth <= 0 || drawableHeight <= 0) return;
        // Preserve the prepared wide composition: the light area stays on the
        // left and the Kremlin remains fully visible on the right. The small
        // upward shift clears the logo area and extends the white fade below.
        float scale = (float) heroImage.getWidth() / drawableWidth;
        float scaledHeight = drawableHeight * scale;
        float dy = -scaledHeight * 0.12f;
        Matrix matrix = new Matrix();
        matrix.setScale(scale, scale);
        matrix.postTranslate(0f, dy);
        heroImage.setImageMatrix(matrix);
    }

    private void markRouteLocationDirty() {
        if (routeId == null) return;
        routeLocationDirty = true;
        getPreferences(MODE_PRIVATE).edit().putBoolean("routeLocationDirty", true).apply();
        showLocationRebuildIfNeeded();
    }

    private void showLocationRebuildIfNeeded() {
        if (routeId == null || !routeLocationDirty) return;
        submit.setText(SUBMIT_LABEL);
        locationStatus.append(" Перестройте маршрут, чтобы учесть новый старт.");
    }

    private void openMap() {
        if (routeId == null || routeCityId == null) return;
        Intent intent = new Intent(this, MapActivity.class);
        intent.putExtra(MapActivity.EXTRA_ROUTE_ID, routeId);
        intent.putExtra(MapActivity.EXTRA_ROUTE_VERSION, routeVersion);
        intent.putExtra(MapActivity.EXTRA_CITY_ID, routeCityId);
        intent.putExtra(MapActivity.EXTRA_SESSION_ID, sessionId());
        intent.putExtra(MapActivity.EXTRA_ROUTE_SNAPSHOT, routeSnapshot);
        intent.putExtra(MapActivity.EXTRA_WALK_STATUS, currentWalkStatus);
        intent.putExtra(MapActivity.EXTRA_HISTORY_READ_ONLY, false);
        if (startLat != null && startLon != null) {
            intent.putExtra(MapActivity.EXTRA_USER_LAT, startLat);
            intent.putExtra(MapActivity.EXTRA_USER_LON, startLon);
        }
        startActivityForResult(intent, ROUTE_SCREEN_REQUEST);
    }

    private void detachFinishedRouteForNewBuild() {
        routeLifecycleGeneration++;
        routeId = null;
        routeVersion = 0;
        routeCityId = null;
        lastSuccessfulResult = null;
        routeSnapshot = null;
        routeFinished = false;
        currentWalkStatus = null;
        walkStateVerified = true;
        walkStateError = null;
        routeLocationDirty = false;
        currentPoints.clear();
        clearActiveWalkState();
        getPreferences(MODE_PRIVATE).edit()
                .remove("routeId").remove("routeVersion").remove("routeCityId")
                .remove("lastSuccessfulResult").remove("routeQuery").remove("routeSnapshot")
                .remove("routeLocationDirty").remove("routeFinished").remove("walkStatus").apply();
        updateQueryEditActions();
        refreshGuestHistory();
    }

    private void openHistoryMap() {
        if (routeId == null || routeCityId == null) return;
        Intent intent = new Intent(this, MapActivity.class);
        intent.putExtra(MapActivity.EXTRA_ROUTE_ID, routeId);
        intent.putExtra(MapActivity.EXTRA_ROUTE_VERSION, routeVersion);
        intent.putExtra(MapActivity.EXTRA_CITY_ID, routeCityId);
        intent.putExtra(MapActivity.EXTRA_SESSION_ID, sessionId());
        intent.putExtra(MapActivity.EXTRA_ROUTE_SNAPSHOT, routeSnapshot);
        intent.putExtra(MapActivity.EXTRA_WALK_STATUS, currentWalkStatus);
        intent.putExtra(MapActivity.EXTRA_HISTORY_READ_ONLY, true);
        startActivityForResult(intent, ROUTE_SCREEN_REQUEST);
    }

    private void returnToCurrentRoute() {
        if (routeId == null || routeCityId == null || requestInFlight) return;
        if (!walkStateVerified) {
            syncWalkStateFromBackend(true);
            return;
        }
        String savedQuery = getPreferences(MODE_PRIVATE).getString("routeQuery", null);
        if (savedQuery != null) query.setText(savedQuery);
        if (lastSuccessfulResult != null) result.setText(lastSuccessfulResult);
        queryEditMode = false;
        persistQueryEditMode();
        updateQueryEditActions();
        String activeWalkId = activeWalkIdForCurrentRoute();
        if (activeWalkId != null && isActiveWalkStatus(currentWalkStatus)) {
            openWalkMap(activeWalkId);
        } else {
            recoverActiveWalkOrOpenRoute();
        }
    }

    private boolean openUnconfirmedSnapshotReadOnly() {
        boolean snapshotValid = ApiClient.isSnapshotValidForOfflineView(routeSnapshot, routeId,
                routeVersion, SystemClock.elapsedRealtime());
        if (!RouteLifecycleRecovery.canOpenUnconfirmedSnapshotAfterSyncFailure(
                walkStateVerified, snapshotValid, true, true)) {
            return false;
        }
        Intent intent = new Intent(this, MapActivity.class);
        intent.putExtra(MapActivity.EXTRA_ROUTE_ID, routeId);
        intent.putExtra(MapActivity.EXTRA_ROUTE_VERSION, routeVersion);
        intent.putExtra(MapActivity.EXTRA_CITY_ID, routeCityId);
        intent.putExtra(MapActivity.EXTRA_SESSION_ID, sessionId());
        intent.putExtra(MapActivity.EXTRA_ROUTE_SNAPSHOT, routeSnapshot);
        intent.putExtra(MapActivity.EXTRA_WALK_STATUS, currentWalkStatus);
        intent.putExtra(MapActivity.EXTRA_WALK_STATUS_UNCONFIRMED, true);
        intent.putExtra(MapActivity.EXTRA_HISTORY_READ_ONLY, true);
        startActivityForResult(intent, ROUTE_SCREEN_REQUEST);
        return true;
    }

    private void recoverActiveWalkOrOpenRoute() {
        if (routeId == null || routeCityId == null || requestInFlight) return;
        final String requestedRouteId = routeId;
        final int requestedGeneration = routeLifecycleGeneration;
        final String owner = sessionId();
        setNetworkBusy(true);
        result.setText("Восстанавливаем сохранённый маршрут…");
        network.execute(() -> {
            ApiClient.WalkResult response;
            try {
                response = ApiClient.getActiveWalk(requestedRouteId, owner);
            } catch (Exception exception) {
                response = new ApiClient.WalkResult(false,
                        "Не удалось проверить активную прогулку.", null, null,
                        0, 0, false, -1, null);
            }
            ApiClient.WalkResult finalResponse = response;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()
                        || !RouteLifecycleRecovery.isCurrentRouteStateRequest(requestedRouteId,
                        requestedGeneration, routeId, routeLifecycleGeneration)) return;
                finishNetwork(0);
                if (finalResponse.success && finalResponse.walkId != null) {
                    currentWalkStatus = finalResponse.status;
                    walkStateVerified = true;
                    getSharedPreferences("active_walk", MODE_PRIVATE).edit()
                            .putString("walkId", finalResponse.walkId)
                            .putString("routeId", requestedRouteId)
                            .putInt("routeVersion", routeVersion).apply();
                    openWalkMap(finalResponse.walkId);
                } else if ("NOT_FOUND".equals(finalResponse.errorCode)) {
                    currentWalkStatus = null;
                    walkStateVerified = true;
                    if (lastSuccessfulResult != null) result.setText(lastSuccessfulResult);
                    openMap();
                } else {
                    walkStateVerified = false;
                    walkStateError = finalResponse.message;
                    result.setText(finalResponse.message);
                }
            });
        });
    }

    private String activeWalkIdForCurrentRoute() {
        if (routeId == null) return null;
        SharedPreferences walk = getSharedPreferences("active_walk", MODE_PRIVATE);
        String activeWalkId = walk.getString("walkId", null);
        String activeRouteId = walk.getString("routeId", null);
        return activeWalkId != null && routeId.equals(activeRouteId) ? activeWalkId : null;
    }

    private void clearActiveWalkState() {
        getSharedPreferences("active_walk", MODE_PRIVATE).edit().clear().apply();
    }

    private void persistQueryEditMode() {
        getPreferences(MODE_PRIVATE).edit().putBoolean("queryEditMode", queryEditMode).apply();
    }

    private void updateQueryEditActions() {
        if (returnToRouteButton == null || routeActions == null || routeCard == null) return;
        boolean hasRoute = routeId != null;
        // A saved route is represented by one compact card. This avoids two large
        // competing buttons when the user returns from an unfinished walk.
        routeActions.setVisibility(View.VISIBLE);
        returnToRouteButton.setVisibility(View.GONE);
        routeCard.setVisibility(hasRoute && !(routeFinished && walkStateVerified)
                ? View.VISIBLE : View.GONE);
        submit.setText(SUBMIT_LABEL);
        if (hasRoute) renderRouteCard(null);
    }

    private void refreshHomeRouteCard() {
        if (routeCard == null || routeId == null) return;
        if (!walkStateVerified) {
            renderRouteCard(null);
            syncWalkStateFromBackend();
            return;
        }
        renderRouteCard(null);
        if (isActiveWalkStatus(currentWalkStatus)) syncWalkStateFromBackend();
    }

    private static boolean isActiveWalkStatus(String status) {
        return "ACTIVE".equals(status) || "PAUSED".equals(status);
    }

    private static boolean isTerminalWalkStatus(String status) {
        return "STOPPED".equals(status) || "COMPLETED".equals(status);
    }

    /** Reconcile persisted recovery hints with the backend without changing walk state. */
    private void syncWalkStateFromBackend() {
        syncWalkStateFromBackend(false);
    }

    private void syncWalkStateFromBackend(boolean allowSnapshotAfterFailure) {
        if (allowSnapshotAfterFailure) openSnapshotAfterWalkSyncFailure = true;
        if (routeId == null || routeCityId == null || walkStateSyncInFlight) return;
        final String requestedRouteId = routeId;
        final int requestedGeneration = routeLifecycleGeneration;
        final String knownWalkId = activeWalkIdForCurrentRoute();
        final String owner = sessionId();
        walkStateSyncInFlight = true;
        walkStateError = null;
        network.execute(() -> {
            ApiClient.WalkResult response = null;
            boolean routeLookupCompleted = false;
            boolean routeFound = false;
            boolean transientFailure = false;
            String error = null;
            try {
                if (knownWalkId != null) response = ApiClient.getWalk(knownWalkId, owner);
                if (response == null || (!response.success
                        && "NOT_FOUND".equals(response.errorCode))) {
                    response = ApiClient.getActiveWalk(requestedRouteId, owner);
                }
                if (!response.success && "NOT_FOUND".equals(response.errorCode)) {
                    ApiClient.Result route = ApiClient.getRoute(requestedRouteId, routeCityId, owner);
                    if (route.success) {
                        routeLookupCompleted = true;
                        routeFound = true;
                        ApiClient.WalkResult latest = ApiClient.getLatestWalkForRoute(
                                requestedRouteId, owner);
                        if (latest.success) {
                            response = latest;
                        } else if (!"NOT_FOUND".equals(latest.errorCode)) {
                            error = latest.message;
                            transientFailure = latest.transientFailure;
                        }
                    } else if ("NOT_FOUND".equals(route.errorCode)) {
                        routeLookupCompleted = true;
                    } else {
                        error = route.message;
                        transientFailure = route.transientFailure;
                    }
                } else if (!response.success) {
                    error = response.message;
                    transientFailure = response.transientFailure;
                }
            } catch (Exception exception) {
                error = "Не удалось синхронизировать прогулку с сервером. Проверьте сеть и повторите попытку.";
                transientFailure = true;
            }
            ApiClient.WalkResult finalResponse = response;
            RouteLifecycleRecovery.HistoryRouteState finalHistoryRouteState =
                    RouteLifecycleRecovery.fromRouteLookup(routeLookupCompleted, routeFound, null);
            String finalError = error;
            boolean finalTransientFailure = transientFailure;
            runOnUiThread(() -> {
                walkStateSyncInFlight = false;
                if (isFinishing() || isDestroyed()
                        || !RouteLifecycleRecovery.isCurrentRouteStateRequest(requestedRouteId,
                        requestedGeneration, routeId, routeLifecycleGeneration)) return;
                boolean openSnapshot = openSnapshotAfterWalkSyncFailure;
                openSnapshotAfterWalkSyncFailure = false;
                if (finalError != null) {
                    walkStateVerified = false;
                    walkStateError = finalError;
                    result.setText(finalError);
                    renderRouteCard(null);
                    if (openSnapshot && finalTransientFailure) {
                        openUnconfirmedSnapshotReadOnly();
                    }
                    return;
                }
                if (finalResponse != null && finalResponse.success
                        && isActiveWalkStatus(finalResponse.status)) {
                    currentWalkStatus = finalResponse.status;
                    routeFinished = false;
                    walkStateVerified = true;
                    getSharedPreferences("active_walk", MODE_PRIVATE).edit()
                            .putString("walkId", finalResponse.walkId)
                            .putString("routeId", requestedRouteId)
                            .putInt("routeVersion", routeVersion).commit();
                    getSharedPreferences(ROUTE_LIFECYCLE_PREFERENCES, MODE_PRIVATE).edit()
                            .remove(FINISHED_ROUTE_ID).apply();
                    persistRouteState(query.getText().toString().trim());
                    renderRouteCard(finalResponse);
                } else if (finalResponse != null && finalResponse.success
                        && isTerminalWalkStatus(finalResponse.status)) {
                    markCurrentRouteFinished(finalResponse.status);
                    updateQueryEditActions();
                    refreshGuestHistory();
                } else if (finalHistoryRouteState == RouteLifecycleRecovery.HistoryRouteState.READY) {
                    // The route itself exists but has no active or terminal
                    // walk. This is the only confirmed READY recovery state.
                    currentWalkStatus = null;
                    routeFinished = false;
                    walkStateVerified = true;
                    walkStateError = null;
                    clearActiveWalkState();
                    persistRouteState(query.getText().toString().trim());
                    renderRouteCard(null);
                } else if (finalHistoryRouteState == RouteLifecycleRecovery.HistoryRouteState.REMOVED) {
                    // Only a route-scoped 404 proves retention removed this
                    // route. A three-item history response cannot do that.
                    clearLocalRouteState("Сохранённый маршрут больше недоступен на backend. Создайте новый маршрут.");
                } else {
                    // An unknown response must never erase the last confirmed
                    // lifecycle hint. The next explicit retry will reconcile it.
                    walkStateVerified = false;
                    walkStateError = "Не удалось подтвердить состояние прогулки. Нажмите карточку, чтобы повторить.";
                    result.setText(walkStateError);
                    renderRouteCard(null);
                }
            });
        });
    }

    private void showDurationOverrunConfirmation(ApiClient.Result response) {
        int projected = response.projectedMinutes;
        int requested = response.requestedMinutes;
        int overrun = response.overrunMinutes;
        String message = "После изменения маршрут займёт около " + formatDuration(projected)
                + " — на " + overrun + " мин. больше выбранных вами "
                + formatDuration(requested) + ". Всё равно применить?";
        new AlertDialog.Builder(this)
                .setMessage(message)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Всё равно применить", (dialog, which) -> applyPointChanges(true))
                .show();
    }

    private static String formatDuration(int minutes) {
        if (minutes < 0) return "неизвестное время";
        int hours = minutes / 60;
        int rest = minutes % 60;
        if (hours == 0) return minutes + " мин.";
        return rest == 0 ? hours + " ч." : hours + " ч " + rest + " мин.";
    }

    private void refreshGuestHistory() {
        if (guestHistoryList == null || guestHistoryScroll == null) return;
        final String currentRouteId = routeId;
        final int requestGeneration = ++guestHistoryRequestGeneration;
        network.execute(() -> {
            List<ApiClient.GuestHistoryItem> items = null;
            String error = null;
            try { items = ApiClient.getGuestHistory(sessionId()); }
            catch (Exception exception) {
                error = "Не удалось загрузить историю. Нажмите, чтобы повторить.";
            }
            List<ApiClient.GuestHistoryItem> finalItems = items;
            String finalError = error;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()
                        || !RouteLifecycleRecovery.isCurrentHistoryResponse(requestGeneration,
                        guestHistoryRequestGeneration)) return;
                if (!RouteLifecycleRecovery.shouldReplaceHistoryCards(finalError == null,
                        requestGeneration, guestHistoryRequestGeneration)) {
                    guestHistoryStatus.setText(finalError);
                    guestHistoryStatus.setVisibility(View.VISIBLE);
                    guestHistoryStatus.setOnClickListener(view -> refreshGuestHistory());
                    return;
                }
                guestHistoryList.removeAllViews();
                guestHistoryStatus.setOnClickListener(null);
                guestHistoryStatus.setText(finalItems.isEmpty() ? "Маршрутов пока нет." : "");
                guestHistoryStatus.setVisibility(finalItems.isEmpty() ? View.VISIBLE : View.GONE);
                boolean recoveredTerminalRoute = false;
                for (ApiClient.GuestHistoryItem item : finalItems) {
                    if (item.routeId.equals(currentRouteId) && item.finished()) {
                        // Ignore a response for a route replaced while the
                        // history request was in flight.
                        if (currentRouteId != null && currentRouteId.equals(routeId)) {
                            markCurrentRouteFinished(item.walkStatus);
                            recoveredTerminalRoute = true;
                        }
                        break;
                    }
                }
                if (recoveredTerminalRoute) updateQueryEditActions();
                int remainingRouteSlots = 20;
                for (ApiClient.GuestHistoryItem item : finalItems) {
                    if (item.routeId.equals(currentRouteId) && !routeFinished) continue;
                    if (remainingRouteSlots-- <= 0) break;
                    addGuestHistoryCard(item);
                }
            });
        });
    }

    private void addGuestHistoryCard(ApiClient.GuestHistoryItem item) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 9), UiKit.dp(this, 9), UiKit.dp(this, 9));
        card.setBackground(UiKit.gradient(new int[]{0xFFF1FBF5, 0xFFFBFDFB}, 18, this));
        card.setElevation(UiKit.dp(this, 1));

        TextView icon = UiKit.label(this, "", 16, UiKit.GREEN);
        icon.setGravity(Gravity.CENTER);
        icon.setCompoundDrawablesWithIntrinsicBounds(0, R.drawable.ic_footsteps, 0, 0);
        icon.setBackground(UiKit.rounded(0xFFDDF8E4, 15, this));
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                UiKit.dp(this, 50), UiKit.dp(this, 50));
        iconParams.rightMargin = UiKit.dp(this, 12);
        card.addView(icon, iconParams);

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = UiKit.label(this, item.title, 15, UiKit.TEXT);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD); title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if ("COMPLETED".equals(item.walkStatus)) title.setText("✓  " + title.getText());
        text.addView(title);
        TextView subtitle = UiKit.label(this, cityName(item.cityId) + " • "
                + formatDuration(item.totalMinutes) + " • " + historyStatusLabel(item.walkStatus),
                12, UiKit.MUTED);
        subtitle.setMaxLines(1);
        subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        text.addView(subtitle);
        card.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setGravity(Gravity.CENTER);
        ImageView chevron = new ImageView(this);
        chevron.setImageResource(R.drawable.ic_chevron_right);
        actions.addView(chevron, new LinearLayout.LayoutParams(
                UiKit.dp(this, 24), UiKit.dp(this, 24)));
        TextView delete = UiKit.label(this, "Удалить", 10, UiKit.RED);
        delete.setPadding(UiKit.dp(this, 5), UiKit.dp(this, 3), UiKit.dp(this, 5), 0);
        boolean canDelete = RouteLifecycleRecovery.canDeleteHistoryRoute(item.walkStatus);
        delete.setAlpha(canDelete ? 1f : 0.45f);
        delete.setContentDescription(canDelete ? "Удалить маршрут" : "Нельзя удалить активную прогулку");
        delete.setOnClickListener(view -> {
            if (canDelete) confirmDeleteGuestHistoryRoute(item);
            else result.setText("Сначала завершите или остановите прогулку.");
        });
        actions.addView(delete, new LinearLayout.LayoutParams(-2, -2));
        card.addView(actions, new LinearLayout.LayoutParams(UiKit.dp(this, 58), -1));
        card.setOnClickListener(view -> openGuestHistoryRoute(item));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, UiKit.dp(this, 76));
        params.bottomMargin = UiKit.dp(this, 8); guestHistoryList.addView(card, params);
    }

    private void confirmDeleteGuestHistoryRoute(ApiClient.GuestHistoryItem item) {
        if (requestInFlight || !RouteLifecycleRecovery.canDeleteHistoryRoute(item.walkStatus)) return;
        new AlertDialog.Builder(this)
                .setTitle("Удалить маршрут?")
                .setMessage("Маршрут исчезнет из гостевой истории. Это действие нельзя отменить.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Удалить", (dialog, which) -> deleteGuestHistoryRoute(item))
                .show();
    }

    private void deleteGuestHistoryRoute(ApiClient.GuestHistoryItem item) {
        final String requestedRouteId = item.routeId;
        final int requestGeneration = ++guestHistoryRequestGeneration;
        setNetworkBusy(true);
        network.execute(() -> {
            ApiClient.Result response;
            try { response = ApiClient.deleteRoute(requestedRouteId, sessionId()); }
            catch (Exception exception) {
                response = new ApiClient.Result(false,
                        "Не удалось удалить маршрут. Проверьте соединение и повторите.", null, 0);
            }
            ApiClient.Result finalResponse = response;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()
                        || requestGeneration != guestHistoryRequestGeneration) return;
                finishNetwork(finalResponse.retryAfterSeconds);
                if (!finalResponse.success) {
                    result.setText(finalResponse.message);
                    return;
                }
                if (requestedRouteId.equals(routeId)) {
                    clearLocalRouteState("Маршрут удалён из гостевой истории.");
                } else {
                    result.setText("Маршрут удалён из гостевой истории.");
                }
                refreshGuestHistory();
            });
        });
    }

    private static String historyStatusLabel(String status) {
        return RouteLifecycleRecovery.historyStatusLabel(status);
    }

    private void openGuestHistoryRoute(ApiClient.GuestHistoryItem item) {
        if (requestInFlight) return;
        setNetworkBusy(true);
        network.execute(() -> {
            ApiClient.Result response;
            try { response = ApiClient.getRoute(item.routeId, item.cityId, sessionId()); }
            catch (Exception exception) { response = new ApiClient.Result(false, "Не удалось открыть маршрут.", null, 0); }
            ApiClient.Result finalResponse = response;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (finalResponse.success) {
                    Intent intent = new Intent(this, MapActivity.class);
                    intent.putExtra(MapActivity.EXTRA_ROUTE_ID, item.routeId);
                    intent.putExtra(MapActivity.EXTRA_ROUTE_VERSION, item.routeVersion);
                    intent.putExtra(MapActivity.EXTRA_CITY_ID, item.cityId);
                    intent.putExtra(MapActivity.EXTRA_SESSION_ID, sessionId());
                    intent.putExtra(MapActivity.EXTRA_ROUTE_SNAPSHOT,
                            ApiClient.routeSnapshot(finalResponse));
                    intent.putExtra(MapActivity.EXTRA_WALK_STATUS, item.walkStatus);
                    intent.putExtra(MapActivity.EXTRA_HISTORY_READ_ONLY, true);
                    startActivityForResult(intent, ROUTE_SCREEN_REQUEST);
                } else result.setText(finalResponse.message);
                finishNetwork(finalResponse.retryAfterSeconds);
            });
        });
    }

    private void renderRouteCard(ApiClient.WalkResult walk) {
        if (routeCard == null || routeId == null) return;
        if (!walkStateVerified) {
            String lastKnownState = historyStatusLabel(currentWalkStatus);
            routeCardTitle.setText(routeCityName() + ": состояние прогулки не подтверждено");
            routeCardSubtitle.setText(walkStateError == null
                    ? "Проверяем состояние на сервере…"
                    : "Последнее состояние: " + lastKnownState
                    + " • нажмите карточку, чтобы повторить");
            routeCardActivity.setVisibility(View.GONE);
            routeCardIcon.setVisibility(View.VISIBLE);
            routeCardIcon.setText("↻");
            routeControlButton.setVisibility(View.GONE);
            routeCard.setOnClickListener(view -> syncWalkStateFromBackend(true));
            return;
        }
        if (routeFinished) {
            routeCardTitle.setText(routeCityName() + ": " + (currentPoints.isEmpty()
                    ? "Маршрут завершён" : currentPoints.get(0).name));
            routeCardSubtitle.setText("Прогулка завершена • нажмите, чтобы посмотреть");
            routeCardActivity.setVisibility(View.GONE);
            routeCardIcon.setVisibility(View.VISIBLE);
            routeCardSubtitle.setText("STOPPED".equals(currentWalkStatus)
                    ? "Прогулка остановлена • нажмите, чтобы посмотреть"
                    : "Маршрут пройден • нажмите, чтобы посмотреть");
            routeCardIcon.setText("✓"); routeCardIcon.setTextColor(UiKit.MUTED);
            routeCardIcon.setBackground(UiKit.rounded(UiKit.SOFT, 18, this));
            routeCard.setBackground(UiKit.bordered(0xFFFFFFFF, 0xFFE4E9E5, 16, this));
            routeControlButton.setVisibility(View.GONE);
            routeCard.setOnClickListener(view -> openHistoryMap());
            return;
        }
        routeControlButton.setVisibility(View.VISIBLE);
        // renderRouteCard() previously left the history click listener behind
        // after a completed route. Always restore normal current-route
        // navigation for READY/ACTIVE/PAUSED states.
        routeCard.setOnClickListener(view -> returnToCurrentRoute());
        boolean active = walk != null && walk.success && ("ACTIVE".equals(walk.status)
                || "PAUSED".equals(walk.status));
        String cityName = routeCityName();
        String title = "Маршрут по " + routeCityPrepositionalName();
        if (!currentPoints.isEmpty()) {
            title = cityName + ": " + currentPoints.get(0).name;
            if (currentPoints.size() > 1) title += " и ещё";
        }
        routeCardTitle.setText(title);
        if (active) {
            int pointNumber = Math.max(1, walk.currentPointOrder + 1);
            boolean paused = "PAUSED".equals(walk.status);
            String status = paused ? "На паузе" : "Сейчас";
            String pointText = "Точка " + pointNumber;
            if (!currentPoints.isEmpty()) {
                pointText += " из " + Math.max(pointNumber, currentPoints.size());
            }
            routeCardSubtitle.setText(status + " • " + pointText);
            routeCardActivity.setVisibility(View.VISIBLE);
            routeCardIcon.setVisibility(View.VISIBLE);
            routeCardActivity.setText(paused ? "Ⅱ  Прогулка на паузе" : "◉  Маршрут идёт");
            routeCardActivity.setTextColor(paused ? 0xFF7C8580 : UiKit.RED);
            routeCard.setBackground(UiKit.bordered(0xFFFFFFFF,
                    paused ? 0xFFDDE3DF : 0xFFFF9B9B, 16, this));
            routeControlButton.setText("Ⅱ / ■");
            routeControlButton.setTextSize(22);
            routeControlButton.setBackground(UiKit.rounded(paused
                    ? 0xFF98A19D : UiKit.RED, 14, this));
            routeControlButton.setContentDescription("Поставить прогулку на паузу или завершить");
            LinearLayout.LayoutParams buttonParams = (LinearLayout.LayoutParams)
                    routeControlButton.getLayoutParams();
            buttonParams.width = UiKit.dp(this, 112);
            buttonParams.height = UiKit.dp(this, 56);
            routeControlButton.setLayoutParams(buttonParams);
            LinearLayout.LayoutParams cardParams = (LinearLayout.LayoutParams) routeCard.getLayoutParams();
            cardParams.height = UiKit.dp(this, 82);
            routeCard.setLayoutParams(cardParams);
        } else {
            routeCardSubtitle.setText("Маршрут готов • начните, когда будете на месте");
            routeCardActivity.setVisibility(View.GONE);
            routeCardIcon.setVisibility(View.GONE);
            routeCard.setBackground(UiKit.bordered(0xFFFFFFFF, 0xFFE4E9E5, 16, this));
            routeControlButton.setText("▶ / ×");
            routeControlButton.setTextSize(18);
            routeControlButton.setBackground(UiKit.rounded(UiKit.GREEN, 14, this));
            routeControlButton.setContentDescription("Начать прогулку или отменить маршрут");
            LinearLayout.LayoutParams buttonParams = (LinearLayout.LayoutParams)
                    routeControlButton.getLayoutParams();
            buttonParams.width = UiKit.dp(this, 96);
            buttonParams.height = UiKit.dp(this, 46);
            routeControlButton.setLayoutParams(buttonParams);
            LinearLayout.LayoutParams cardParams = (LinearLayout.LayoutParams) routeCard.getLayoutParams();
            cardParams.height = UiKit.dp(this, 66);
            routeCard.setLayoutParams(cardParams);
        }
        routeControlButton.setEnabled(!requestInFlight);
    }

    private String routeCityName() {
        if ("tula".equals(routeCityId)) return "Тула";
        if ("vladimir".equals(routeCityId)) return "Владимир";
        if ("moscow".equals(routeCityId)) return "Москва";
        if ("borovsk".equals(routeCityId)) return "Боровск";
        if ("nizhny_novgorod".equals(routeCityId)) return "Нижний Новгород";
        return "город";
    }

    private String routeCityPrepositionalName() {
        if ("tula".equals(routeCityId)) return "Туле";
        if ("vladimir".equals(routeCityId)) return "Владимиру";
        if ("moscow".equals(routeCityId)) return "Москве";
        if ("borovsk".equals(routeCityId)) return "Боровске";
        if ("nizhny_novgorod".equals(routeCityId)) return "Нижнем Новгороде";
        return "городе";
    }

    private void showRouteControlMenu() {
        if (requestInFlight || routeId == null) return;
        if (!walkStateVerified) {
            syncWalkStateFromBackend();
            return;
        }
        String walkId = activeWalkIdForCurrentRoute();
        if (walkId == null) {
            new AlertDialog.Builder(this)
                    .setTitle("Маршрут готов")
                    .setItems(new String[]{"Начать прогулку", "Отменить маршрут"},
                            (dialog, which) -> {
                                if (which == 0) startWalkOrContinue();
                                else confirmRouteReset();
                            })
                    .show();
            return;
        }
        showHomeWalkMenu(walkId);
    }

    private void showHomeWalkMenu(String walkId) {
        final String requestedWalkId = walkId;
        final String requestedRouteId = routeId;
        final int requestedGeneration = routeLifecycleGeneration;
        network.execute(() -> {
            ApiClient.WalkResult response;
            try {
                response = ApiClient.getWalk(requestedWalkId, sessionId());
            } catch (Exception exception) {
                response = new ApiClient.WalkResult(false, "Не удалось загрузить прогулку.",
                        requestedWalkId, null, 0, 0, false, -1, null);
            }
            ApiClient.WalkResult finalResponse = response;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()
                        || !RouteLifecycleRecovery.isCurrentRouteStateRequest(requestedRouteId,
                        requestedGeneration, routeId, routeLifecycleGeneration)) return;
                if (!finalResponse.success) {
                    result.setText(finalResponse.message);
                    return;
                }
                if (isTerminalWalkStatus(finalResponse.status)) {
                    markCurrentRouteFinished(finalResponse.status);
                    updateQueryEditActions();
                    refreshGuestHistory();
                    return;
                }
                if (!isActiveWalkStatus(finalResponse.status)) {
                    syncWalkStateFromBackend();
                    return;
                }
                currentWalkStatus = finalResponse.status;
                boolean paused = "PAUSED".equals(finalResponse.status);
                String[] actions = paused
                        ? new String[]{"Продолжить прогулку", "Завершить прогулку"}
                        : new String[]{"Поставить на паузу", "Завершить прогулку"};
                new AlertDialog.Builder(this)
                        .setTitle("Управление прогулкой")
                        .setItems(actions, (dialog, which) -> {
                            if (which == 0) sendHomeWalkAction(requestedWalkId,
                                    paused ? "RESUME" : "PAUSE");
                            else confirmHomeWalkStop(requestedWalkId);
                        })
                        .show();
            });
        });
    }

    private void confirmHomeWalkStop(String walkId) {
        new AlertDialog.Builder(this)
                .setTitle("Завершить прогулку?")
                .setMessage("Прогулка закончится, но маршрут останется на главном экране.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Завершить", (dialog, which) -> sendHomeWalkAction(walkId, "STOP"))
                .show();
    }

    private void sendHomeWalkAction(String walkId, String action) {
        if (requestInFlight) return;
        setNetworkBusy(true);
        final String requestedRouteId = routeId;
        final int requestedGeneration = routeLifecycleGeneration;
        final String requestedWalkId = walkId;
        network.execute(() -> {
            ApiClient.WalkResult response;
            try {
                response = ApiClient.walkAction(walkId, sessionId(), action);
            } catch (Exception exception) {
                response = new ApiClient.WalkResult(false, "Не удалось изменить состояние прогулки.",
                        walkId, null, 0, 0, false, -1, null);
            }
            ApiClient.WalkResult finalResponse = response;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()
                        || !RouteLifecycleRecovery.isCurrentRouteStateRequest(requestedRouteId,
                        requestedGeneration, routeId, routeLifecycleGeneration)
                        || !requestedWalkId.equals(activeWalkIdForCurrentRoute())) return;
                if (finalResponse.success && ("ACTIVE".equals(finalResponse.status)
                        || "PAUSED".equals(finalResponse.status))) {
                    currentWalkStatus = finalResponse.status;
                    walkStateVerified = true;
                    renderRouteCard(finalResponse);
                } else if (finalResponse.success) {
                    markCurrentRouteFinished(finalResponse.status);
                    updateQueryEditActions();
                    refreshGuestHistory();
                } else {
                    result.setText(finalResponse.message);
                }
                finishNetwork(0);
            });
        });
    }

    private void startWalkOrContinue() {
        if (requestInFlight || routeId == null || routeCityId == null) return;
        if (!walkStateVerified) {
            syncWalkStateFromBackend();
            return;
        }
        SharedPreferences walk = getSharedPreferences("active_walk", MODE_PRIVATE);
        String activeWalkId = walk.getString("walkId", null);
        String activeRouteId = walk.getString("routeId", null);
        if (activeWalkId != null && routeId.equals(activeRouteId)) {
            if (isActiveWalkStatus(currentWalkStatus)) openWalkMap(activeWalkId);
            else syncWalkStateFromBackend();
            return;
        }
        setNetworkBusy(true);
        result.setText("Запускаем прогулку…");
        final String requestedRouteId = routeId;
        final int requestedVersion = routeVersion;
        final int requestedGeneration = routeLifecycleGeneration;
        final String owner = sessionId();
        network.execute(() -> {
            ApiClient.WalkResult response;
            try {
                response = ApiClient.startWalk(
                        requestedRouteId, requestedVersion, owner);
            } catch (Exception exception) {
                response = new ApiClient.WalkResult(false,
                        "Не удалось запустить прогулку. Проверьте backend.", null, null,
                        0, 0, false, -1, null);
            }
            ApiClient.WalkResult finalResponse = response;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()
                        || !RouteLifecycleRecovery.isCurrentRouteStateRequest(requestedRouteId,
                        requestedGeneration, routeId, routeLifecycleGeneration)) return;
                if (finalResponse.success) {
                    currentWalkStatus = finalResponse.status;
                    routeFinished = false;
                    walkStateVerified = true;
                    walkStateError = null;
                    getSharedPreferences("active_walk", MODE_PRIVATE).edit()
                            .putString("walkId", finalResponse.walkId)
                            .putString("routeId", requestedRouteId)
                            .putInt("routeVersion", requestedVersion).apply();
                    startWalkButton.setText("Продолжить прогулку");
                    result.setText(lastSuccessfulResult == null ? finalResponse.message
                            : lastSuccessfulResult + "\n\n" + finalResponse.message);
                    openWalkMap(finalResponse.walkId);
                } else {
                    result.setText((lastSuccessfulResult == null ? "" :
                            lastSuccessfulResult + "\n\n") + finalResponse.message);
                }
                finishNetwork(0);
            });
        });
    }

    private void openWalkMap(String walkId) {
        Intent intent = new Intent(this, MapActivity.class);
        intent.putExtra(MapActivity.EXTRA_ROUTE_ID, routeId);
        intent.putExtra(MapActivity.EXTRA_ROUTE_VERSION, routeVersion);
        intent.putExtra(MapActivity.EXTRA_CITY_ID, routeCityId);
        intent.putExtra(MapActivity.EXTRA_SESSION_ID, sessionId());
        intent.putExtra(MapActivity.EXTRA_ROUTE_SNAPSHOT, routeSnapshot);
        intent.putExtra(MapActivity.EXTRA_WALK_STATUS, currentWalkStatus);
        intent.putExtra(MapActivity.EXTRA_WALK_ID, walkId);
        intent.putExtra(MapActivity.EXTRA_HISTORY_READ_ONLY, false);
        startActivityForResult(intent, ROUTE_SCREEN_REQUEST);
    }

    private void confirmRouteReset() {
        if (requestInFlight || routeId == null) return;
        new AlertDialog.Builder(this)
                .setTitle("Сбросить маршрут?")
                .setMessage("Запрос, точки и построенный маршрут будут удалены.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Сбросить", (dialog, which) -> resetRoute())
                .show();
    }

    private void resetRoute() {
        final String requestedRouteId = routeId;
        final String owner = sessionId();
        setNetworkBusy(true);
        result.setText("Сбрасываем маршрут…");
        network.execute(() -> {
            ApiClient.Result response;
            try {
                response = ApiClient.deleteRoute(requestedRouteId, owner);
            } catch (Exception exception) {
                response = new ApiClient.Result(false,
                        "Backend недоступен: маршрут сброшен только в приложении.", null, 0);
            }
            ApiClient.Result finalResponse = response;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                clearLocalRouteState(finalResponse.success
                        ? "Маршрут полностью сброшен. Можно составить новый."
                        : finalResponse.message);
                finishNetwork(0);
            });
        });
    }

    private void clearLocalRouteState(String message) {
        routeLifecycleGeneration++;
        routeId = null;
        routeVersion = 0;
        routeCityId = null;
        lastSuccessfulResult = null;
        routeSnapshot = null;
        routeFinished = false;
        routeLocationDirty = false;
        queryEditMode = false;
        retryAllowedAtMillis = 0;
        currentPoints.clear();
        foundPlaces.clear();
        query.setText("");
        placeSearch.setText("");
        pointEditor.setVisibility(View.GONE);
        submit.setText(SUBMIT_LABEL);
        editPointsButton.setEnabled(false);
        startWalkButton.setEnabled(false);
        startWalkButton.setVisibility(View.GONE);
        mapButton.setEnabled(false);
        resetRouteButton.setVisibility(View.GONE);
        result.setText(message);
        getPreferences(MODE_PRIVATE).edit()
                .remove("routeId").remove("routeVersion").remove("routeCityId")
                .remove("lastSuccessfulResult").remove("routeQuery")
                .remove("routeSnapshot")
                .remove("routeLocationDirty").remove("queryEditMode").remove("routeFinished")
                .remove("walkStatus").apply();
        clearActiveWalkState();
        updateQueryEditActions();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ROUTE_CHAT_REQUEST) {
            // Chat is a child UI flow, not a network request owned by this
            // Activity. Always release the pre-launch busy guard first.
            setNetworkBusy(false);
            if (resultCode == RESULT_OK && data != null) {
                if (data.getBooleanExtra(RouteChatActivity.EXTRA_RESET_ROUTE, false)) {
                    clearLocalRouteState("Маршрут сброшен. Можно составить новый.");
                    refreshGuestHistory();
                    return;
                }
                routeId = data.getStringExtra(RouteChatActivity.EXTRA_ROUTE_ID);
                routeLifecycleGeneration++;
                routeVersion = data.getIntExtra(RouteChatActivity.EXTRA_ROUTE_VERSION, 0);
                routeCityId = data.getStringExtra(RouteChatActivity.EXTRA_CITY);
                routeSnapshot = data.getStringExtra(RouteChatActivity.EXTRA_SNAPSHOT);
                ApiClient.Result restored = ApiClient.routeFromSnapshot(routeSnapshot);
                if (restored != null) { currentPoints.clear(); currentPoints.addAll(restored.points); lastSuccessfulResult = restored.message; }
                routeFinished = false; routeLocationDirty = false;
                quickFiltersDirty = false;
                currentWalkStatus = null; walkStateVerified = true; walkStateError = null;
                if (routeId != null && routeCityId != null && lastSuccessfulResult != null) {
                    persistRouteState(data.getStringExtra(RouteChatActivity.EXTRA_QUERY));
                    updateQueryEditActions(); refreshHomeRouteCard(); refreshGuestHistory();
                    if (data.getBooleanExtra(RouteChatActivity.EXTRA_OPEN_ROUTE, false)) openMap();
                }
            }
            return;
        }
        if (requestCode != ROUTE_SCREEN_REQUEST) return;
        if (resultCode != RESULT_OK || data == null) {
            if (routeId != null) {
                // RESULT_CANCELED also arrives when Android kills the isolated
                // map process. Do not turn that into an edit request.
                syncWalkStateFromBackend();
                result.setText("Экран карты завершился, состояние прогулки проверяется.");
            }
            refreshHomeRouteCard();
            if (RouteLifecycleRecovery.shouldRefreshHistory(
                    RouteLifecycleRecovery.HistoryRefreshEvent.MAP_RESULT_CANCELED)) {
                refreshGuestHistory();
            }
            return;
        }
        String returnedWalkId = data.getStringExtra(MapActivity.EXTRA_WALK_ID);
        String returnedWalkRouteId = data.getStringExtra(MapActivity.EXTRA_ROUTE_ID);
        if (returnedWalkId != null && returnedWalkRouteId != null) {
            getSharedPreferences("active_walk", MODE_PRIVATE).edit()
                    .putString("walkId", returnedWalkId)
                    .putString("routeId", returnedWalkRouteId).commit();
            currentWalkStatus = "ACTIVE";
            walkStateVerified = true;
        }
        String action = data.getStringExtra(MapActivity.EXTRA_RESULT_ACTION);
        if (MapActivity.ACTION_CANCEL_ROUTE.equals(action)) {
            clearLocalRouteState("Маршрут отменён. Можно составить новый.");
        } else if (MapActivity.ACTION_WALK_STOPPED.equals(action)) {
            markCurrentRouteFinished(data.getStringExtra(MapActivity.EXTRA_WALK_STATUS));
            updateQueryEditActions();
        } else if (MapActivity.ACTION_EDIT_QUERY.equals(action)) {
            queryEditMode = true;
            persistQueryEditMode();
            updateQueryEditActions();
            query.requestFocus();
            query.setSelection(query.getText().length());
            result.setText("Измените пожелания или вернитесь к текущему маршруту.");
        } else if (MapActivity.ACTION_EDIT_POINTS.equals(action)) {
            loadPointEditor();
        }
        refreshHomeRouteCard();
        if (RouteLifecycleRecovery.shouldRefreshHistory(
                RouteLifecycleRecovery.HistoryRefreshEvent.MAP_RESULT_OK)) {
            refreshGuestHistory();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (startWalkButton == null) return;
        if (locationListener == null && !currentStartLocationIsUsable()
                && (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED)) {
            requestCurrentLocation();
        }
        if (routeId != null) syncWalkStateFromBackend();
        SharedPreferences walk = getSharedPreferences("active_walk", MODE_PRIVATE);
        String activeWalkId = walk.getString("walkId", null);
        String activeRouteId = walk.getString("routeId", null);
        boolean currentWalkActive = activeWalkId != null && routeId != null
                && routeId.equals(activeRouteId) && isActiveWalkStatus(currentWalkStatus);
        startWalkButton.setText(currentWalkActive
                ? "Продолжить прогулку" : "Начать прогулку");
        if (currentWalkActive) {
            submit.setEnabled(!requestInFlight);
            returnToRouteButton.setEnabled(!requestInFlight);
            editPointsButton.setEnabled(false);
            resetRouteButton.setEnabled(false);
        } else if (!requestInFlight) {
            submit.setEnabled(true);
            editPointsButton.setEnabled(routeId != null && !currentRouteHasGroups());
            resetRouteButton.setEnabled(routeId != null);
        }
        refreshHomeRouteCard();
        if (RouteLifecycleRecovery.shouldRefreshHistory(
                RouteLifecycleRecovery.HistoryRefreshEvent.ACTIVITY_RESUMED)) {
            refreshGuestHistory();
        }
    }

    private boolean currentStartLocationIsUsable() {
        return startLat != null && startLon != null && startAccuracyMeters != null
                && new RouteStartLocation(startLat, startLon, startAccuracyMeters,
                startMeasuredAtMillis).isFreshAndAccurate(System.currentTimeMillis());
    }

    private boolean currentRouteHasGroups() {
        ApiClient.Result saved = ApiClient.routeFromSnapshot(routeSnapshot);
        return saved != null && saved.routeGroups != null && !saved.routeGroups.isEmpty();
    }

    @Override protected void onDestroy() {
        if (cityMenu != null) {
            cityMenu.dismiss();
            cityMenu = null;
        }
        if (locationTimeout != null) {
            uiHandler.removeCallbacks(locationTimeout);
            locationTimeout = null;
        }
        if (locationManager != null && locationListener != null) {
            locationManager.removeUpdates(locationListener);
            locationListener = null;
        }
        network.shutdownNow();
        super.onDestroy();
    }
}
