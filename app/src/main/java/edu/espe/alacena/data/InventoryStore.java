package edu.espe.alacena.data;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import edu.espe.alacena.model.Inventory;
import edu.espe.alacena.model.Movement;

public final class InventoryStore {
    private static final String STATE = "catalog_v4";
    private static final String COFFEE_ID = "cafe";
    private static final Pattern HAS_ALNUM = Pattern.compile(".*[\\p{L}\\p{N}].*");
    private static final List<String> DEFAULT_CATEGORIES = Arrays.asList(
            "Bebidas", "Desechables", "Insumos", "General");

    private final SharedPreferences preferences;

    public InventoryStore(Context context) {
        preferences = context.getSharedPreferences("inventory", Context.MODE_PRIVATE);
        if (!preferences.contains(STATE)) initialize();
    }

    private State buildDefaultState() {
        State state = new State();
        state.widgetId = COFFEE_ID;
        state.categories.addAll(DEFAULT_CATEGORIES);
        state.products.add(new Inventory(COFFEE_ID, "Café de altura", "Bebidas", 24, 10));
        state.products.add(new Inventory("vasos", "Vasos térmicos 12oz", "Desechables", 8, 12));
        state.products.add(new Inventory("filtros", "Filtros V60", "Insumos", 36, 10));
        state.products.add(new Inventory("leche", "Leche de almendra", "Bebidas", 0, 6));
        for (Inventory product : state.products) {
            if (product.quantity > 0) record(state, product, product.quantity, "Saldo inicial");
        }
        return state;
    }

    private void initialize() {
        save(buildDefaultState());
    }

    public List<Inventory> products() {
        List<Inventory> products = read().products;
        products.sort(Comparator.comparingInt((Inventory p) -> p.isOutOfStock() ? 0 : (p.isLowStock() ? 1 : 2))
                .thenComparing(product -> product.name, String.CASE_INSENSITIVE_ORDER));
        return products;
    }

    public List<String> categories() {
        List<String> list = read().categories;
        list.sort(String.CASE_INSENSITIVE_ORDER);
        return list;
    }

    public String addCategory(String rawName) {
        String clean = normalizeSpaces(rawName);
        if (clean.isEmpty() || clean.length() > 32) {
            throw new IllegalArgumentException("Escribe una categoría de 1 a 32 caracteres.");
        }
        if (!HAS_ALNUM.matcher(clean).matches()) {
            throw new IllegalArgumentException("La categoría debe incluir letras o números.");
        }
        State state = read();
        for (String existing : state.categories) {
            if (existing.equalsIgnoreCase(clean)) {
                throw new IllegalArgumentException("Esa categoría ya existe.");
            }
        }
        state.categories.add(clean);
        save(state);
        return clean;
    }

    public void deleteCategory(String categoryName) {
        State state = read();
        if (state.categories.size() <= 1) {
            throw new IllegalArgumentException("Debe existir al menos una categoría.");
        }
        for (Inventory product : state.products) {
            if (product.category.equalsIgnoreCase(categoryName)) {
                throw new IllegalArgumentException("Está en uso por «" + product.name + "».");
            }
        }
        String found = null;
        for (String c : state.categories) {
            if (c.equalsIgnoreCase(categoryName)) {
                found = c;
                break;
            }
        }
        if (found != null) {
            state.categories.remove(found);
            save(state);
        }
    }

    public List<Movement> history() {
        return read().history;
    }

    public Inventory widgetProduct() {
        State state = read();
        return state.productOrFirst(state.widgetId);
    }

    public int widgetPosition() {
        List<Inventory> ordered = products();
        Inventory current = widgetProduct();
        for (int i = 0; i < ordered.size(); i++) {
            if (ordered.get(i).id.equals(current.id)) return i + 1;
        }
        return 1;
    }

    public int productCount() {
        return read().products.size();
    }

    public void selectForWidget(String id) {
        State state = read();
        state.product(id);
        state.widgetId = id;
        save(state);
    }

    public void cycleWidgetProduct(int step) {
        List<Inventory> ordered = products();
        if (ordered.size() <= 1) return;
        State state = read();
        int currentIndex = 0;
        for (int i = 0; i < ordered.size(); i++) {
            if (ordered.get(i).id.equals(state.widgetId)) {
                currentIndex = i;
                break;
            }
        }
        int nextIndex = (currentIndex + step) % ordered.size();
        if (nextIndex < 0) nextIndex += ordered.size();
        state.widgetId = ordered.get(nextIndex).id;
        save(state);
    }

    public void addProduct(String name, String category, int quantity, int minimum) {
        State state = read();
        String cleanName = checkProduct(state, null, name, minimum);
        if (quantity < 0 || quantity > Inventory.MAXIMUM) {
            throw new IllegalArgumentException("La cantidad inicial debe estar entre 0 y 9999.");
        }
        String cleanCategory = ensureCategory(state, category);
        Inventory product = new Inventory(UUID.randomUUID().toString(), cleanName, cleanCategory, quantity, minimum);
        state.products.add(product);
        if (quantity > 0) record(state, product, quantity, "Saldo inicial");
        save(state);
    }

    public void editProduct(String id, String name, String category, int minimum) {
        State state = read();
        Inventory current = state.product(id);
        String cleanName = checkProduct(state, id, name, minimum);
        String cleanCategory = ensureCategory(state, category);
        if (current.name.equals(cleanName)
                && current.category.equals(cleanCategory)
                && current.minimum == minimum) {
            return;
        }
        state.products.set(state.products.indexOf(current),
                new Inventory(id, cleanName, cleanCategory, current.quantity, minimum));
        save(state);
    }

    public void deleteProduct(String id) {
        State state = read();
        if (state.products.size() <= 1) {
            throw new IllegalArgumentException("Debe quedar al menos un producto.");
        }
        Inventory target = state.product(id);
        state.products.remove(target);
        if (id.equals(state.widgetId)) {
            state.widgetId = state.products.get(0).id;
        }
        save(state);
    }

    public void adjust(String id, int difference, String source) {
        if (difference == 0) throw new IllegalArgumentException("Indica al menos una unidad.");
        State state = read();
        Inventory old = state.product(id);
        Inventory updated = old.adjust(difference);
        state.products.set(state.products.indexOf(old), updated);
        String cleanSource = normalizeSpaces(source);
        record(state, updated, difference, cleanSource.isEmpty() ? "Manual" : cleanSource);
        save(state);
    }

    private static String normalizeSpaces(String text) {
        if (text == null) return "";
        return text.trim().replaceAll("\\s+", " ");
    }

    private static String ensureCategory(State state, String category) {
        String clean = normalizeSpaces(category);
        if (clean.isEmpty()) {
            return state.categories.isEmpty() ? "General" : state.categories.get(0);
        }
        for (String existing : state.categories) {
            if (existing.equalsIgnoreCase(clean)) return existing;
        }
        state.categories.add(clean);
        return clean;
    }

    private static String checkProduct(State state, String id, String name, int minimum) {
        String cleanName = normalizeSpaces(name);
        if (cleanName.isEmpty() || cleanName.length() > 48) {
            throw new IllegalArgumentException("Escribe un nombre de 1 a 48 caracteres.");
        }
        if (!HAS_ALNUM.matcher(cleanName).matches()) {
            throw new IllegalArgumentException("El nombre debe incluir letras o números.");
        }
        if (minimum < 0 || minimum > Inventory.MAXIMUM) {
            throw new IllegalArgumentException("El stock mínimo debe estar entre 0 y 9999.");
        }
        for (Inventory product : state.products) {
            if (!product.id.equals(id) && product.name.equalsIgnoreCase(cleanName)) {
                throw new IllegalArgumentException("Ya existe un producto con ese nombre.");
            }
        }
        return cleanName;
    }

    private static void record(State state, Inventory product, int difference, String source) {
        state.history.add(0, new Movement(product.name, difference, product.quantity,
                System.currentTimeMillis(), source));
        if (state.history.size() > 200) {
            state.history.subList(200, state.history.size()).clear();
        }
    }

    private State read() {
        try {
            JSONObject json = new JSONObject(preferences.getString(STATE, "{}"));
            State state = new State();
            state.widgetId = json.optString("widgetId", COFFEE_ID);

            JSONArray cats = json.optJSONArray("categories");
            if (cats != null) {
                for (int i = 0; i < cats.length(); i++) {
                    String cat = normalizeSpaces(cats.optString(i, ""));
                    if (!cat.isEmpty()) state.categories.add(cat);
                }
            }
            if (state.categories.isEmpty()) {
                state.categories.addAll(DEFAULT_CATEGORIES);
            }

            JSONArray products = json.optJSONArray("products");
            if (products != null) {
                for (int i = 0; i < products.length(); i++) {
                    JSONObject product = products.getJSONObject(i);
                    String category = product.optString("category", "General");
                    state.products.add(new Inventory(
                            product.getString("id"),
                            product.getString("name"),
                            category,
                            product.getInt("quantity"),
                            product.getInt("minimum")));
                    ensureCategory(state, category);
                }
            }

            if (state.products.isEmpty()) {
                State fallback = buildDefaultState();
                save(fallback);
                return fallback;
            }

            JSONArray history = json.optJSONArray("history");
            if (history != null) {
                for (int i = 0; i < history.length(); i++) {
                    JSONObject event = history.getJSONObject(i);
                    state.history.add(new Movement(
                            event.getString("product"),
                            event.getInt("difference"),
                            event.getInt("balance"),
                            event.getLong("time"),
                            event.getString("source")));
                }
            }
            return state;
        } catch (JSONException error) {
            State fallback = buildDefaultState();
            save(fallback);
            return fallback;
        }
    }

    private void save(State state) {
        try {
            JSONArray cats = new JSONArray();
            for (String category : state.categories) {
                cats.put(category);
            }
            JSONArray products = new JSONArray();
            for (Inventory product : state.products) {
                products.put(new JSONObject()
                        .put("id", product.id)
                        .put("name", product.name)
                        .put("category", product.category)
                        .put("quantity", product.quantity)
                        .put("minimum", product.minimum));
            }
            JSONArray history = new JSONArray();
            for (Movement event : state.history) {
                history.put(new JSONObject()
                        .put("product", event.product)
                        .put("difference", event.difference)
                        .put("balance", event.balance)
                        .put("time", event.time)
                        .put("source", event.source));
            }
            JSONObject json = new JSONObject()
                    .put("widgetId", state.widgetId)
                    .put("categories", cats)
                    .put("products", products)
                    .put("history", history);
            preferences.edit().putString(STATE, json.toString()).apply();
        } catch (JSONException error) {
            throw new IllegalStateException("No se pudo guardar el inventario.", error);
        }
    }

    public void listen(SharedPreferences.OnSharedPreferenceChangeListener listener) {
        preferences.registerOnSharedPreferenceChangeListener(listener);
    }

    public void stopListening(SharedPreferences.OnSharedPreferenceChangeListener listener) {
        preferences.unregisterOnSharedPreferenceChangeListener(listener);
    }

    private static final class State {
        final List<String> categories = new ArrayList<>();
        final List<Inventory> products = new ArrayList<>();
        final List<Movement> history = new ArrayList<>();
        String widgetId;

        Inventory product(String id) {
            for (Inventory product : products) {
                if (product.id.equals(id)) return product;
            }
            throw new IllegalArgumentException("El producto ya no está disponible.");
        }

        Inventory productOrFirst(String id) {
            for (Inventory product : products) {
                if (product.id.equals(id)) return product;
            }
            return products.get(0);
        }
    }
}
