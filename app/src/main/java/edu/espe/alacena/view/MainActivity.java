package edu.espe.alacena.view;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import edu.espe.alacena.R;
import edu.espe.alacena.data.InventoryStore;
import edu.espe.alacena.model.Inventory;
import edu.espe.alacena.model.Movement;
import edu.espe.alacena.widget.InventoryWidget;

public final class MainActivity extends Activity {
    public static final String OPEN_PRODUCT = "open_product";
    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
    private static final int PAGE_SIZE = 30;

    private static final int FILTER_ALL = 0;
    private static final int FILTER_LOW = 1;
    private static final int FILTER_EMPTY = 2;

    private InventoryStore store;
    private LinearLayout content;
    private LinearLayout footer;
    private ScrollView scroll;
    private LinearLayout catalogListContainer;

    private boolean showHistory;
    private String detailId;
    private String searchQuery = "";
    private int activeFilter = FILTER_ALL;
    private int historyLimit = PAGE_SIZE;
    private String lastAnimatedProductId;

    private final SharedPreferences.OnSharedPreferenceChangeListener listener =
            (preferences, key) -> render(true, false);

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_main);
        store = new InventoryStore(this);
        content = findViewById(R.id.content);
        footer = findViewById(R.id.footer);
        scroll = findViewById(R.id.scroll);

        if (saved != null) {
            showHistory = saved.getBoolean("history");
            detailId = saved.getString("detail");
            searchQuery = saved.getString("search", "");
            activeFilter = saved.getInt("filter", FILTER_ALL);
        } else {
            detailId = getIntent().getStringExtra(OPEN_PRODUCT);
        }

        View root = findViewById(R.id.screen);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            }
            return insets;
        });
        root.requestApplyInsets();

        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::goBack);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String target = intent.getStringExtra(OPEN_PRODUCT);
        if (target != null) {
            detailId = target;
            showHistory = false;
            render(false, true);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("history", showHistory);
        state.putString("detail", detailId);
        state.putString("search", searchQuery);
        state.putInt("filter", activeFilter);
    }

    @Override
    @SuppressLint("GestureBackNavigation")
    public void onBackPressed() {
        goBack();
    }

    private void goBack() {
        if (detailId != null || showHistory) {
            detailId = null;
            showHistory = false;
            render(false, true);
        } else {
            finish();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        store.listen(listener);
        render(true, true);
    }

    @Override
    protected void onStop() {
        store.stopListening(listener);
        super.onStop();
    }

    private void render(boolean retainScroll, boolean animateEntrance) {
        int y = retainScroll ? scroll.getScrollY() : 0;
        content.removeAllViews();
        footer.removeAllViews();
        footer.setVisibility(View.GONE);
        catalogListContainer = null;

        List<Inventory> products = store.products();
        Inventory widget = store.widgetProduct();

        if (detailId != null) {
            for (Inventory product : products) {
                if (detailId.equals(product.id)) {
                    renderProductDetail(product, product.id.equals(widget.id), animateEntrance);
                    restoreScroll(y);
                    return;
                }
            }
            detailId = null;
        }

        renderTopBar();
        renderUnderlineTabs();
        if (showHistory) {
            renderHistory(animateEntrance);
        } else {
            renderCatalog(products, widget, animateEntrance);
        }
        restoreScroll(y);
    }

    private void restoreScroll(int y) {
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void renderTopBar() {
        LinearLayout bar = row();
        bar.addView(icon(R.drawable.ic_alacena, 28));

        TextView brand = text("Alacena", 20, R.color.ink, "sans-serif-black");
        brand.setPadding(dp(10), 0, 0, 0);
        brand.setLetterSpacing(-0.02f);
        bar.addView(brand, weight());

        bar.addView(textActionButton("Categorías", 0, view -> showCategoriesDialog()), WRAP, WRAP);
        gapHorizontal(bar, 2);
        bar.addView(textActionButton("Widget", R.drawable.ic_widget, view -> showWidgetInfo()), WRAP, WRAP);
        content.addView(bar, MATCH, WRAP);
        gap(content, 12);
    }

    private void renderUnderlineTabs() {
        LinearLayout tabs = row();
        tabs.addView(underlineTab("Inventario", !showHistory, false), weight());
        tabs.addView(underlineTab("Movimientos", showHistory, true), weight());
        content.addView(tabs, MATCH, WRAP);
        hairline(content, R.color.rule);
        gap(content, 16);
    }

    private View underlineTab(String label, boolean active, boolean history) {
        LinearLayout col = column();
        TextView tv = text(label, 14, active ? R.color.primary : R.color.muted,
                active ? "sans-serif-medium" : "sans-serif");
        tv.setGravity(Gravity.CENTER);
        tv.setMinHeight(dp(38));
        tv.setOnClickListener(view -> {
            if (showHistory == history) return;
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            showHistory = history;
            render(false, true);
        });
        col.addView(tv, MATCH, WRAP);
        View indicator = new View(this);
        indicator.setBackgroundColor(color(active ? R.color.primary : android.R.color.transparent));
        col.addView(indicator, MATCH, dp(2));
        return col;
    }

    private void renderCatalog(List<Inventory> products, Inventory widget, boolean animateEntrance) {
        int totalUnits = 0;
        int lowCount = 0;
        int emptyCount = 0;
        for (Inventory product : products) {
            totalUnits += product.quantity;
            if (product.isOutOfStock()) {
                emptyCount++;
            } else if (product.isLowStock()) {
                lowCount++;
            }
        }

        // Resumen compacto y sobrio en azul petróleo (20% primario)
        LinearLayout hero = row();
        hero.setBackground(primaryHeroBackground(12));
        hero.setPadding(dp(18), dp(16), dp(18), dp(16));

        LinearLayout leftCol = column();
        TextView totalNumber = tabularText(Integer.toString(totalUnits), 32, R.color.widget_text, "sans-serif-black");
        leftCol.addView(totalNumber);
        leftCol.addView(text("unidades", 12, R.color.widget_muted, "sans-serif"));
        hero.addView(leftCol, weight());

        LinearLayout rightCol = column();
        rightCol.setGravity(Gravity.END);
        rightCol.addView(text(products.size() + " productos", 13.5f, R.color.widget_text, "sans-serif-medium"));
        gap(rightCol, 3);
        int alerts = lowCount + emptyCount;
        String alertLine = alerts == 0 ? "✓ Sin alertas"
                : (emptyCount > 0 ? "✕ " + emptyCount + " agotado" + (emptyCount > 1 ? "s" : "")
                : "▲ " + lowCount + " stock bajo");
        int alertColor = alerts == 0 ? R.color.widget_ok
                : (emptyCount > 0 ? R.color.widget_empty : R.color.widget_low);
        rightCol.addView(text(alertLine, 12.5f, alertColor, "sans-serif-medium"));
        hero.addView(rightCol, WRAP, WRAP);

        content.addView(hero, MATCH, WRAP);
        if (animateEntrance) animateSlideIn(hero, 0);
        gap(content, 14);

        // Buscador minimalista (nombre o categoría)
        LinearLayout searchWrap = row();
        searchWrap.setBackground(roundedBox(R.color.paper, 10, R.color.rule, 1));
        searchWrap.setPadding(dp(14), dp(2), dp(10), dp(2));

        EditText searchInput = new EditText(this);
        searchInput.setBackground(null);
        searchInput.setSingleLine(true);
        searchInput.setHint("Buscar...");
        searchInput.setHintTextColor(color(R.color.muted));
        searchInput.setTextColor(color(R.color.ink));
        searchInput.setTextSize(14);
        searchInput.setMinHeight(dp(40));
        searchInput.setText(searchQuery);
        searchInput.setSelection(searchQuery.length());
        searchWrap.addView(searchInput, weight());

        TextView clearSearch = text("✕", 13, R.color.muted, "sans-serif-medium");
        clearSearch.setPadding(dp(8), dp(8), dp(4), dp(8));
        clearSearch.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
        clearSearch.setOnClickListener(view -> searchInput.setText(""));
        searchWrap.addView(clearSearch, WRAP, WRAP);
        content.addView(searchWrap, MATCH, WRAP);
        gap(content, 10);

        // Filtros sobrios
        HorizontalScrollView filterScroll = new HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout filters = row();
        filters.addView(filterTab("Todos " + products.size(), FILTER_ALL), WRAP, WRAP);
        gapHorizontal(filters, 18);
        filters.addView(filterTab("▲ Bajo " + lowCount, FILTER_LOW), WRAP, WRAP);
        gapHorizontal(filters, 18);
        filters.addView(filterTab("✕ Agotados " + emptyCount, FILTER_EMPTY), WRAP, WRAP);
        filterScroll.addView(filters, WRAP, WRAP);
        content.addView(filterScroll, MATCH, WRAP);
        gap(content, 12);

        catalogListContainer = column();
        content.addView(catalogListContainer, MATCH, WRAP);
        populateCatalogList(products, widget, animateEntrance);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s == null ? "" : s.toString();
                clearSearch.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                populateCatalogList(store.products(), store.widgetProduct(), false);
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        footer.setVisibility(View.VISIBLE);
        footer.addView(accentButton("Agregar producto", R.drawable.ic_add, view -> productForm(null)), MATCH, WRAP);
    }

    private void populateCatalogList(List<Inventory> allProducts, Inventory widget, boolean animate) {
        if (catalogListContainer == null) return;
        catalogListContainer.removeAllViews();

        String query = searchQuery.trim().toLowerCase(Locale.ROOT);
        List<Inventory> filtered = new ArrayList<>();
        for (Inventory product : allProducts) {
            if (activeFilter == FILTER_LOW && !product.isLowStock()) continue;
            if (activeFilter == FILTER_EMPTY && !product.isOutOfStock()) continue;
            if (!query.isEmpty()) {
                boolean match = product.name.toLowerCase(Locale.ROOT).contains(query)
                        || product.category.toLowerCase(Locale.ROOT).contains(query);
                if (!match) continue;
            }
            filtered.add(product);
        }

        if (filtered.isEmpty()) {
            LinearLayout emptyBox = column();
            emptyBox.setBackground(roundedBox(R.color.paper, 10, R.color.rule, 1));
            emptyBox.setPadding(dp(20), dp(24), dp(20), dp(24));
            emptyBox.setGravity(Gravity.CENTER_HORIZONTAL);
            emptyBox.addView(text("Sin resultados", 14, R.color.muted, "sans-serif-medium"));
            catalogListContainer.addView(emptyBox, MATCH, WRAP);
            return;
        }

        for (int i = 0; i < filtered.size(); i++) {
            Inventory product = filtered.get(i);
            View card = buildProductCard(product, widget.id.equals(product.id));
            catalogListContainer.addView(card, MATCH, WRAP);
            if (animate) animateSlideIn(card, (i + 1) * 30L);
            gap(catalogListContainer, 8);
        }
    }

    private View buildProductCard(Inventory product, boolean featured) {
        LinearLayout card = column();
        card.setBackground(rippleCard(R.color.paper, 10, R.color.rule));
        card.setPadding(dp(15), dp(13), dp(15), dp(13));
        card.setOnClickListener(view -> {
            detailId = product.id;
            render(false, true);
        });

        LinearLayout topRow = row();
        TextView name = text(product.name, 15.5f, R.color.ink, "sans-serif-medium");
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        topRow.addView(name, weight());
        gapHorizontal(topRow, 10);
        topRow.addView(statusInline(product), WRAP, WRAP);
        card.addView(topRow, MATCH, WRAP);

        gap(card, 4);
        LinearLayout bottomRow = row();
        LinearLayout metaCol = column();
        LinearLayout subRow = row();
        subRow.addView(text(product.category + " · Mín. " + product.minimum, 12, R.color.muted, "sans-serif"));
        if (featured) {
            subRow.addView(text(" · ● Widget", 12, R.color.status_info, "sans-serif-medium"));
        }
        metaCol.addView(subRow, MATCH, WRAP);
        gap(metaCol, 6);

        TextView qtyView = tabularText(
                Integer.toString(product.quantity),
                23,
                product.isOutOfStock() ? R.color.status_empty
                        : (product.isLowStock() ? R.color.status_low : R.color.ink),
                "sans-serif-black");
        metaCol.addView(qtyView);
        bottomRow.addView(metaCol, weight());

        if (product.id.equals(lastAnimatedProductId)) {
            lastAnimatedProductId = null;
            popView(qtyView);
        }

        TextView minusBtn = stepperButton("−", false, product.quantity > 0,
                view -> quickAdjust(product, -1, "Ajuste", view));
        bottomRow.addView(minusBtn, dp(34), dp(34));
        gapHorizontal(bottomRow, 8);

        TextView plusBtn = stepperButton("+", true, product.quantity < Inventory.MAXIMUM,
                view -> quickAdjust(product, 1, "Ajuste", view));
        bottomRow.addView(plusBtn, dp(34), dp(34));

        card.addView(bottomRow, MATCH, WRAP);
        return card;
    }

    private void renderProductDetail(Inventory product, boolean featured, boolean animateEntrance) {
        LinearLayout navRow = row();
        navRow.addView(textActionButton("Inventario", R.drawable.ic_back, view -> goBack()), WRAP, WRAP);
        navRow.addView(new View(this), weight());
        navRow.addView(textActionButton("Editar", 0, view -> productForm(product)), WRAP, WRAP);
        content.addView(navRow, MATCH, WRAP);
        gap(content, 14);

        content.addView(text(product.category, 13, R.color.muted, "sans-serif"));
        gap(content, 3);
        TextView titleView = text(product.name, 24, R.color.ink, "sans-serif-black");
        titleView.setLetterSpacing(-0.02f);
        content.addView(titleView, MATCH, WRAP);
        gap(content, 16);

        // Tarjeta de existencias sobria
        LinearLayout balance = column();
        balance.setBackground(primaryHeroBackground(12));
        balance.setPadding(dp(20), dp(18), dp(20), dp(16));

        int onDarkStatus = product.isOutOfStock() ? R.color.widget_empty
                : (product.isLowStock() ? R.color.widget_low : R.color.widget_ok);

        LinearLayout numRow = row();
        numRow.setGravity(Gravity.BOTTOM);
        TextView bigCount = tabularText(
                Integer.toString(product.quantity),
                46,
                product.isOutOfStock() ? R.color.widget_empty : R.color.widget_text,
                "sans-serif-black");
        bigCount.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        numRow.addView(bigCount);
        TextView unitSuffix = text(" u.", 15, R.color.widget_muted, "sans-serif");
        unitSuffix.setPadding(dp(4), 0, 0, dp(7));
        numRow.addView(unitSuffix, weight());
        TextView statusWord = text(product.statusSymbol() + " " + product.statusLabel(), 13, onDarkStatus, "sans-serif-medium");
        statusWord.setPadding(0, 0, 0, dp(7));
        numRow.addView(statusWord);
        balance.addView(numRow, MATCH, WRAP);

        if (product.id.equals(lastAnimatedProductId)) {
            lastAnimatedProductId = null;
            popView(bigCount);
        }

        gap(balance, 10);
        balance.addView(createProgressBar(product.stockPercent(), R.color.widget_track, onDarkStatus), MATCH, dp(3));
        gap(balance, 8);
        balance.addView(text("Mínimo: " + product.minimum + " u.", 12, R.color.widget_muted, "sans-serif"));
        content.addView(balance, MATCH, WRAP);
        if (animateEntrance) animateSlideIn(balance, 0);
        gap(content, 16);

        // Una sola fila limpia de ajuste rápido
        LinearLayout quickRow = row();
        quickRow.addView(stepTile("−5", false, product.quantity >= 5,
                v -> quickAdjust(product, -5, "Ajuste", v)), weight());
        gapHorizontal(quickRow, 8);
        quickRow.addView(stepTile("−1", false, product.quantity >= 1,
                v -> quickAdjust(product, -1, "Ajuste", v)), weight());
        gapHorizontal(quickRow, 8);
        quickRow.addView(stepTile("+1", true, product.quantity + 1 <= Inventory.MAXIMUM,
                v -> quickAdjust(product, 1, "Ajuste", v)), weight());
        gapHorizontal(quickRow, 8);
        quickRow.addView(stepTile("+5", true, product.quantity + 5 <= Inventory.MAXIMUM,
                v -> quickAdjust(product, 5, "Ajuste", v)), weight());
        content.addView(quickRow, MATCH, WRAP);
        gap(content, 12);

        LinearLayout customRow = row();
        Button outBtn = secondaryButton("Salida", view -> movementForm(product, false));
        outBtn.setEnabled(product.quantity > 0);
        customRow.addView(outBtn, weight());
        gapHorizontal(customRow, 10);
        Button inBtn = primaryButton("Entrada", 0, view -> movementForm(product, true));
        inBtn.setEnabled(product.quantity < Inventory.MAXIMUM);
        customRow.addView(inBtn, weight());
        content.addView(customRow, MATCH, WRAP);
        gap(content, 20);

        hairline(content, R.color.rule);
        gap(content, 12);

        if (featured) {
            content.addView(secondaryButton("Fijar widget en escritorio", view -> pinWidget()), MATCH, WRAP);
        } else {
            content.addView(secondaryButton("Mostrar en el widget", view -> {
                store.selectForWidget(product.id);
                InventoryWidget.refreshAll(this);
                Toast.makeText(this, "Widget actualizado", Toast.LENGTH_SHORT).show();
            }), MATCH, WRAP);
        }

        gap(content, 8);
        Button deleteBtn = new Button(this, null, android.R.attr.borderlessButtonStyle);
        deleteBtn.setText("Eliminar producto");
        deleteBtn.setAllCaps(false);
        deleteBtn.setTextSize(14);
        deleteBtn.setTypeface(face("sans-serif-medium"));
        deleteBtn.setTextColor(color(R.color.status_empty));
        deleteBtn.setMinHeight(dp(44));
        deleteBtn.setOnClickListener(view -> confirmDelete(product));
        content.addView(deleteBtn, MATCH, WRAP);
    }

    private void renderHistory(boolean animateEntrance) {
        List<Movement> events = store.history();
        if (events.isEmpty()) {
            content.addView(text("Sin movimientos registrados.", 14, R.color.muted, "sans-serif"));
            return;
        }

        SimpleDateFormat dayFormat = new SimpleDateFormat("d 'de' MMMM", new Locale("es", "EC"));
        SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", new Locale("es", "EC"));
        String currentDay = "";
        int limit = Math.min(events.size(), historyLimit);

        for (int i = 0; i < limit; i++) {
            Movement event = events.get(i);
            Date date = new Date(event.time);
            String day = dayFormat.format(date);
            if (!day.equals(currentDay)) {
                if (!currentDay.isEmpty()) gap(content, 16);
                content.addView(text(day, 12.5f, R.color.primary, "sans-serif-medium"));
                gap(content, 6);
                hairline(content, R.color.rule);
                currentDay = day;
            }

            LinearLayout item = row();
            item.setPadding(0, dp(11), 0, dp(11));

            LinearLayout info = column();
            info.addView(text(event.product, 14.5f, R.color.ink, "sans-serif-medium"));
            gap(info, 2);
            int sourceColor = "Widget".equals(event.source) || event.source.startsWith("Widget")
                    ? R.color.status_info : R.color.muted;
            info.addView(text(timeFormat.format(date) + " · " + event.source, 12, sourceColor, "sans-serif"));
            item.addView(info, weight());

            boolean inbound = event.difference > 0;
            LinearLayout right = column();
            right.setGravity(Gravity.END);
            String delta = (inbound ? "+" : "−") + Math.abs(event.difference);
            right.addView(tabularText(delta, 16, inbound ? R.color.status_ok : R.color.status_empty, "sans-serif-black"));
            right.addView(text("Saldo " + event.balance, 11.5f, R.color.muted, "sans-serif"));
            item.addView(right, WRAP, WRAP);

            content.addView(item, MATCH, WRAP);
            hairline(content, R.color.rule);
            if (animateEntrance && i < 8) animateSlideIn(item, i * 25L);
        }

        if (events.size() > historyLimit) {
            gap(content, 14);
            content.addView(secondaryButton("Ver más", view -> {
                historyLimit += PAGE_SIZE;
                render(true, false);
            }), MATCH, WRAP);
        }
    }

    // --- Gestión de categorías con validación y confirmación ---

    private void showCategoriesDialog() {
        LinearLayout container = column();
        container.setPadding(dp(20), dp(12), dp(20), dp(8));

        LinearLayout addRow = row();
        EditText newCatInput = new EditText(this);
        newCatInput.setSingleLine(true);
        newCatInput.setHint("Nueva categoría");
        newCatInput.setHintTextColor(color(R.color.muted));
        newCatInput.setTextColor(color(R.color.ink));
        newCatInput.setTextSize(14.5f);
        newCatInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        newCatInput.setBackground(roundedBox(R.color.surface_subtle, 8, R.color.rule, 1));
        newCatInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        newCatInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        addRow.addView(newCatInput, weight());
        gapHorizontal(addRow, 8);

        Button addBtn = primaryButton("Crear", 0, null);
        addBtn.setMinHeight(dp(42));
        addBtn.setMinimumHeight(dp(42));
        addRow.addView(addBtn, WRAP, WRAP);
        container.addView(addRow, MATCH, WRAP);

        TextView errorView = text("", 12.5f, R.color.status_empty, "sans-serif-medium");
        errorView.setVisibility(View.GONE);
        gap(container, 6);
        container.addView(errorView, MATCH, WRAP);
        gap(container, 12);

        LinearLayout listBox = column();
        container.addView(listBox, MATCH, WRAP);

        Runnable rebuildList = new Runnable() {
            @Override
            public void run() {
                listBox.removeAllViews();
                List<String> categories = store.categories();
                for (int i = 0; i < categories.size(); i++) {
                    String cat = categories.get(i);
                    LinearLayout r = row();
                    r.setPadding(0, dp(10), 0, dp(10));
                    r.addView(text(cat, 14.5f, R.color.ink, "sans-serif-medium"), weight());
                    TextView remove = text("Eliminar", 12.5f, R.color.status_empty, "sans-serif-medium");
                    remove.setPadding(dp(8), dp(4), dp(4), dp(4));
                    remove.setOnClickListener(v -> confirmDeleteCategory(cat, errorView, this));
                    r.addView(remove, WRAP, WRAP);
                    listBox.addView(r, MATCH, WRAP);
                    if (i < categories.size() - 1) hairline(listBox, R.color.rule);
                }
            }
        };
        rebuildList.run();

        addBtn.setOnClickListener(v -> {
            try {
                store.addCategory(newCatInput.getText().toString());
                newCatInput.setText("");
                errorView.setVisibility(View.GONE);
                rebuildList.run();
            } catch (IllegalArgumentException err) {
                errorView.setText(err.getMessage());
                errorView.setVisibility(View.VISIBLE);
            }
        });

        ScrollView scrollWrapper = new ScrollView(this);
        scrollWrapper.addView(container);

        new AlertDialog.Builder(this)
                .setTitle("Categorías")
                .setView(scrollWrapper)
                .setPositiveButton("Cerrar", null)
                .show();
    }

    private void confirmDeleteCategory(String category, TextView errorView, Runnable onDeleted) {
        new AlertDialog.Builder(this)
                .setTitle("Eliminar categoría")
                .setMessage("¿Eliminar la categoría «" + category + "»?")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Eliminar", (d, w) -> {
                    try {
                        store.deleteCategory(category);
                        errorView.setVisibility(View.GONE);
                        onDeleted.run();
                    } catch (IllegalArgumentException err) {
                        errorView.setText(err.getMessage());
                        errorView.setVisibility(View.VISIBLE);
                    }
                })
                .show();
    }

    private void promptInlineNewCategory(ArrayAdapter<String> adapter, Spinner spinner) {
        LinearLayout box = formContainer();
        EditText input = inputField(box, "Nombre de la categoría", false, "");
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        showFormDialog("Nueva categoría", box, input, () -> {
            String created = store.addCategory(input.getText().toString());
            List<String> updated = store.categories();
            adapter.clear();
            adapter.addAll(updated);
            adapter.notifyDataSetChanged();
            int idx = updated.indexOf(created);
            if (idx >= 0) spinner.setSelection(idx);
        });
    }

    private void quickAdjust(Inventory product, int delta, String source, View anchor) {
        try {
            anchor.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            lastAnimatedProductId = product.id;
            store.adjust(product.id, delta, source);
            InventoryWidget.refreshAll(this);
        } catch (IllegalArgumentException error) {
            Toast.makeText(this, error.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmDelete(Inventory product) {
        new AlertDialog.Builder(this)
                .setTitle("Eliminar producto")
                .setMessage("¿Eliminar «" + product.name + "»?")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Eliminar", (dialog, which) -> {
                    try {
                        store.deleteProduct(product.id);
                        detailId = null;
                        InventoryWidget.refreshAll(this);
                        render(false, true);
                    } catch (IllegalArgumentException error) {
                        Toast.makeText(this, error.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void productForm(Inventory product) {
        LinearLayout form = formContainer();
        EditText name = inputField(form, "Nombre del producto", false, product == null ? "" : product.name);

        form.addView(text("Categoría", 13, R.color.ink_soft, "sans-serif-medium"));
        gap(form, 5);
        LinearLayout catRow = row();
        Spinner categorySpinner = new Spinner(this);
        List<String> categories = new ArrayList<>(store.categories());
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, categories);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        categorySpinner.setAdapter(adapter);
        categorySpinner.setBackground(roundedBox(R.color.surface_subtle, 8, R.color.rule, 1));
        categorySpinner.setPadding(dp(8), dp(6), dp(8), dp(6));
        categorySpinner.setMinimumHeight(dp(44));
        if (product != null) {
            for (int i = 0; i < categories.size(); i++) {
                if (categories.get(i).equalsIgnoreCase(product.category)) {
                    categorySpinner.setSelection(i);
                    break;
                }
            }
        }
        catRow.addView(categorySpinner, weight());
        gapHorizontal(catRow, 8);

        TextView quickNewCat = stepperButton("+", true, true,
                v -> promptInlineNewCategory(adapter, categorySpinner));
        quickNewCat.setContentDescription("Crear nueva categoría");
        catRow.addView(quickNewCat, dp(42), dp(42));
        form.addView(catRow, MATCH, WRAP);
        gap(form, 12);

        EditText minimum = inputField(form, "Stock mínimo", true,
                product == null ? "" : Integer.toString(product.minimum));
        EditText quantity = product == null ? inputField(form, "Cantidad inicial", true, "") : null;

        showFormDialog(product == null ? "Agregar producto" : "Editar producto", form, name, () -> {
            int threshold = parseNumber(minimum, "Indica un stock mínimo válido (0 a 9999).");
            Object selected = categorySpinner.getSelectedItem();
            String selectedCategory = selected == null ? "General" : selected.toString();
            if (product == null) {
                int initial = parseNumber(quantity, "Indica la cantidad inicial (0 a 9999).");
                store.addProduct(name.getText().toString(), selectedCategory, initial, threshold);
            } else {
                store.editProduct(product.id, name.getText().toString(), selectedCategory, threshold);
            }
        });
    }

    private void movementForm(Inventory product, boolean inbound) {
        LinearLayout form = formContainer();
        int maxAllowed = inbound ? (Inventory.MAXIMUM - product.quantity) : product.quantity;
        String hintLine = product.name + " · Disponibles: " + product.quantity
                + (inbound ? "" : " (máx. salida " + maxAllowed + ")");
        form.addView(text(hintLine, 13, R.color.muted, "sans-serif"));
        gap(form, 12);
        EditText quantity = inputField(form, "Unidades", true, "");
        EditText note = inputField(form, "Nota (opcional)", false, "");

        showFormDialog(inbound ? "Entrada" : "Salida", form, quantity, () -> {
            int amount = parseNumber(quantity, "Ingresa una cantidad entre 1 y " + maxAllowed + ".");
            if (amount <= 0) {
                throw new IllegalArgumentException("La cantidad debe ser mayor a 0.");
            }
            String label = note.getText().toString().trim();
            lastAnimatedProductId = product.id;
            store.adjust(product.id, inbound ? amount : -amount, label.isEmpty() ? "Manual" : label);
        });
    }

    private void showFormDialog(String title, LinearLayout form, EditText focused, Runnable save) {
        TextView errorLabel = text("", 13, R.color.status_empty, "sans-serif-medium");
        errorLabel.setVisibility(View.GONE);
        form.addView(errorLabel, MATCH, WRAP);

        ScrollView wrapper = new ScrollView(this);
        wrapper.addView(form);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(wrapper)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Guardar", null)
                .create();

        dialog.setOnShowListener(ignored -> {
            focused.requestFocus();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(
                        WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
            Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            positive.setOnClickListener(view -> {
                positive.setEnabled(false);
                try {
                    save.run();
                    InventoryWidget.refreshAll(this);
                    dialog.dismiss();
                } catch (IllegalArgumentException error) {
                    errorLabel.setText(error.getMessage());
                    errorLabel.setVisibility(View.VISIBLE);
                    positive.setEnabled(true);
                }
            });
        });
        dialog.show();
    }

    private void showWidgetInfo() {
        Inventory selected = store.widgetProduct();
        new AlertDialog.Builder(this)
                .setTitle("Widget")
                .setMessage(selected.name + " (" + selected.category + " · " + selected.quantity + " u.)\n\n"
                        + "Usa ‹ y › en el escritorio para cambiar de producto y −1, +1 o +5 para ajustar.")
                .setNegativeButton("Cerrar", null)
                .setPositiveButton(R.string.pin_widget, (dialog, button) -> pinWidget())
                .show();
    }

    private void pinWidget() {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        ComponentName provider = new ComponentName(this, InventoryWidget.class);
        if (manager.isRequestPinAppWidgetSupported()
                && manager.requestPinAppWidget(provider, null, null)) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.pin_widget)
                .setMessage(R.string.widget_manual)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    // --- Componentes minimalistas ---

    private int statusColor(Inventory product) {
        if (product.isOutOfStock()) return R.color.status_empty;
        if (product.isLowStock()) return R.color.status_low;
        return R.color.status_ok;
    }

    private View filterTab(String label, int filterValue) {
        boolean active = activeFilter == filterValue;
        LinearLayout col = column();
        TextView tv = text(label, 13, active ? R.color.primary : R.color.muted,
                active ? "sans-serif-medium" : "sans-serif");
        tv.setPadding(0, dp(4), 0, dp(5));
        col.addView(tv, WRAP, WRAP);
        View line = new View(this);
        line.setBackgroundColor(color(active ? R.color.primary : android.R.color.transparent));
        col.addView(line, MATCH, dp(2));
        col.setOnClickListener(view -> {
            if (activeFilter == filterValue) return;
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            activeFilter = filterValue;
            render(true, false);
        });
        return col;
    }

    private View statusInline(Inventory product) {
        return text(product.statusSymbol() + " " + product.statusLabel(), 12, statusColor(product), "sans-serif-medium");
    }

    private TextView stepperButton(String symbol, boolean primary, boolean enabled, View.OnClickListener click) {
        TextView btn = new TextView(this);
        btn.setText(symbol);
        btn.setGravity(Gravity.CENTER);
        btn.setTextSize(17);
        btn.setTypeface(face("sans-serif-medium"));
        btn.setEnabled(enabled);
        if (primary) {
            btn.setTextColor(color(enabled ? R.color.on_brand : R.color.disabled_text));
            btn.setBackground(rippleCard(enabled ? R.color.primary : R.color.disabled_surface, 8,
                    enabled ? R.color.primary : R.color.disabled_surface));
        } else {
            btn.setTextColor(color(enabled ? R.color.ink : R.color.disabled_text));
            btn.setBackground(rippleCard(enabled ? R.color.surface_subtle : R.color.disabled_surface, 8,
                    R.color.rule));
        }
        if (enabled) btn.setOnClickListener(click);
        return btn;
    }

    private View stepTile(String label, boolean positive, boolean enabled, View.OnClickListener click) {
        TextView tile = new TextView(this);
        tile.setText(label);
        tile.setGravity(Gravity.CENTER);
        tile.setTextSize(14.5f);
        tile.setTypeface(face("sans-serif-medium"));
        tile.setMinHeight(dp(42));
        tile.setEnabled(enabled);
        int fg = !enabled ? R.color.disabled_text : (positive ? R.color.status_ok : R.color.status_empty);
        tile.setTextColor(color(fg));
        tile.setBackground(rippleCard(enabled ? R.color.paper : R.color.disabled_surface, 8, R.color.rule));
        if (enabled) tile.setOnClickListener(click);
        return tile;
    }

    private ProgressBar createProgressBar(int percent, int trackColorRes, int fillColorRes) {
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(Math.max(0, Math.min(100, percent)));

        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(dp(2));
        track.setColor(color(trackColorRes));

        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(dp(2));
        fill.setColor(color(fillColorRes));
        ClipDrawable clip = new ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL);

        LayerDrawable layers = new LayerDrawable(new Drawable[]{track, clip});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        bar.setProgressDrawable(layers);
        return bar;
    }

    private Button textActionButton(String title, int drawableStart, View.OnClickListener listener) {
        Button btn = new Button(this, null, android.R.attr.borderlessButtonStyle);
        btn.setText(title);
        btn.setAllCaps(false);
        btn.setTextSize(13.5f);
        btn.setTypeface(face("sans-serif-medium"));
        btn.setTextColor(color(R.color.primary));
        btn.setMinHeight(dp(36));
        btn.setMinimumHeight(dp(36));
        btn.setPadding(dp(8), dp(6), dp(8), dp(6));
        if (drawableStart != 0) {
            btn.setCompoundDrawablesRelativeWithIntrinsicBounds(drawableStart, 0, 0, 0);
            btn.setCompoundDrawablePadding(dp(5));
        }
        btn.setOnClickListener(listener);
        return btn;
    }

    private Button accentButton(String title, int drawableStart, View.OnClickListener listener) {
        Button btn = new Button(this, null, android.R.attr.borderlessButtonStyle);
        btn.setText(title);
        btn.setAllCaps(false);
        btn.setTypeface(face("sans-serif-medium"));
        btn.setTextSize(14.5f);
        btn.setMinHeight(dp(48));
        btn.setMinimumHeight(dp(48));
        btn.setPadding(dp(16), dp(10), dp(16), dp(10));
        btn.setTextColor(getResources().getColorStateList(R.color.action_text, getTheme()));
        btn.setBackgroundResource(R.drawable.bg_action_accent);
        if (drawableStart != 0) {
            btn.setCompoundDrawablesRelativeWithIntrinsicBounds(drawableStart, 0, 0, 0);
            btn.setCompoundDrawablePadding(dp(8));
        }
        btn.setOnClickListener(listener);
        return btn;
    }

    private Button primaryButton(String title, int drawableStart, View.OnClickListener listener) {
        Button btn = new Button(this, null, android.R.attr.borderlessButtonStyle);
        btn.setText(title);
        btn.setAllCaps(false);
        btn.setTypeface(face("sans-serif-medium"));
        btn.setTextSize(14);
        btn.setMinHeight(dp(46));
        btn.setMinimumHeight(dp(46));
        btn.setPadding(dp(14), dp(10), dp(14), dp(10));
        btn.setTextColor(getResources().getColorStateList(R.color.action_text, getTheme()));
        btn.setBackgroundResource(R.drawable.bg_action_add);
        if (drawableStart != 0) {
            btn.setCompoundDrawablesRelativeWithIntrinsicBounds(drawableStart, 0, 0, 0);
            btn.setCompoundDrawablePadding(dp(8));
        }
        btn.setOnClickListener(listener);
        return btn;
    }

    private Button secondaryButton(String title, View.OnClickListener listener) {
        Button btn = new Button(this, null, android.R.attr.borderlessButtonStyle);
        btn.setText(title);
        btn.setAllCaps(false);
        btn.setTypeface(face("sans-serif-medium"));
        btn.setTextSize(14);
        btn.setMinHeight(dp(46));
        btn.setMinimumHeight(dp(46));
        btn.setPadding(dp(14), dp(10), dp(14), dp(10));
        btn.setTextColor(getResources().getColorStateList(R.color.secondary_action_text, getTheme()));
        btn.setBackgroundResource(R.drawable.bg_action_remove);
        btn.setOnClickListener(listener);
        return btn;
    }

    private LinearLayout formContainer() {
        LinearLayout form = column();
        form.setPadding(dp(22), dp(12), dp(22), dp(8));
        return form;
    }

    private EditText inputField(LinearLayout parent, String label, boolean numeric, String value) {
        parent.addView(text(label, 13, R.color.ink_soft, "sans-serif-medium"));
        gap(parent, 5);
        EditText field = new EditText(this);
        field.setSingleLine();
        field.setTextColor(color(R.color.ink));
        field.setTextSize(15);
        field.setPadding(dp(12), dp(10), dp(12), dp(10));
        field.setBackground(roundedBox(R.color.surface_subtle, 8, R.color.rule, 1));
        field.setInputType(numeric ? InputType.TYPE_CLASS_NUMBER
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(numeric ? 4 : 48)});
        field.setText(value);
        parent.addView(field, MATCH, WRAP);
        gap(parent, 12);
        return field;
    }

    private int parseNumber(EditText field, String message) {
        try {
            return Integer.parseInt(field.getText().toString().trim());
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(message);
        }
    }

    private TextView text(String value, float sizeSp, int colorRes, String family) {
        TextView tv = new TextView(this);
        tv.setText(value);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color(colorRes));
        tv.setIncludeFontPadding(false);
        tv.setTypeface(face(family));
        return tv;
    }

    private TextView tabularText(String value, float sizeSp, int colorRes, String family) {
        TextView tv = text(value, sizeSp, colorRes, family);
        tv.setFontFeatureSettings("tnum");
        return tv;
    }

    private void animateSlideIn(View view, long delayMs) {
        view.setAlpha(0f);
        view.setTranslationY(dp(8));
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delayMs)
                .setDuration(200)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    private void popView(View view) {
        view.setScaleX(0.90f);
        view.setScaleY(0.90f);
        view.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220)
                .setInterpolator(new OvershootInterpolator(2.0f))
                .start();
    }

    private GradientDrawable primaryHeroBackground(int radiusDp) {
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{color(R.color.widget_bg_start), color(R.color.widget_bg_end)});
        bg.setCornerRadius(dp(radiusDp));
        bg.setStroke(dp(1), color(R.color.widget_border));
        return bg;
    }

    private GradientDrawable roundedBox(int fillRes, int radiusDp, int strokeRes, int strokeDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color(fillRes));
        bg.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) bg.setStroke(dp(strokeDp), color(strokeRes));
        return bg;
    }

    private Drawable rippleCard(int fillRes, int radiusDp, int strokeRes) {
        GradientDrawable contentDrawable = roundedBox(fillRes, radiusDp, strokeRes, 1);
        GradientDrawable mask = roundedBox(R.color.paper, radiusDp, R.color.paper, 0);
        return new RippleDrawable(ColorStateList.valueOf(0x1A1F4E79), contentDrawable, mask);
    }

    private ImageView icon(int resource, int sizeDp) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(resource);
        iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBaselineAligned(false);
        return row;
    }

    private LinearLayout column() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, WRAP, 1f);
    }

    private void gap(LinearLayout parent, int heightDp) {
        parent.addView(new View(this), dp(1), dp(heightDp));
    }

    private void gapHorizontal(LinearLayout parent, int widthDp) {
        parent.addView(new View(this), dp(widthDp), 1);
    }

    private void hairline(LinearLayout parent, int colorRes) {
        View line = new View(this);
        line.setBackgroundColor(color(colorRes));
        parent.addView(line, MATCH, dp(1));
    }

    private int color(int resource) {
        return getColor(resource);
    }

    private Typeface face(String family) {
        return Typeface.create(family, Typeface.NORMAL);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
