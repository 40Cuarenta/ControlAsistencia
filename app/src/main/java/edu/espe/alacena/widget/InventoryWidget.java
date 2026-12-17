package edu.espe.alacena.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.RemoteViews;

import edu.espe.alacena.R;
import edu.espe.alacena.data.InventoryStore;
import edu.espe.alacena.model.Inventory;
import edu.espe.alacena.view.MainActivity;

public final class InventoryWidget extends AppWidgetProvider {
    private static final String ADD_ONE = "edu.espe.alacena.ADD_UNIT";
    private static final String ADD_FIVE = "edu.espe.alacena.ADD_FIVE_UNITS";
    private static final String REMOVE_ONE = "edu.espe.alacena.REMOVE_UNIT";
    private static final String PREV_PRODUCT = "edu.espe.alacena.PREV_PRODUCT";
    private static final String NEXT_PRODUCT = "edu.espe.alacena.NEXT_PRODUCT";
    private static final String PRODUCT = "product";
    private static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        manager.updateAppWidget(ids, createViews(context));
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (ADD_ONE.equals(action) || ADD_FIVE.equals(action) || REMOVE_ONE.equals(action)) {
            InventoryStore store = new InventoryStore(context);
            Inventory product = store.widgetProduct();
            String expectedId = intent.getStringExtra(PRODUCT);
            if (expectedId == null || product.id.equals(expectedId)) {
                if (ADD_ONE.equals(action) && product.quantity < Inventory.MAXIMUM) {
                    store.adjust(product.id, 1, "Widget");
                } else if (ADD_FIVE.equals(action) && product.quantity < Inventory.MAXIMUM) {
                    int delta = Math.min(5, Inventory.MAXIMUM - product.quantity);
                    if (delta > 0) store.adjust(product.id, delta, "Widget (+5)");
                } else if (REMOVE_ONE.equals(action) && product.quantity > 0) {
                    store.adjust(product.id, -1, "Widget");
                }
            }
            refreshAll(context);
        } else if (PREV_PRODUCT.equals(action)) {
            new InventoryStore(context).cycleWidgetProduct(-1);
            refreshAll(context);
        } else if (NEXT_PRODUCT.equals(action)) {
            new InventoryStore(context).cycleWidgetProduct(1);
            refreshAll(context);
        } else {
            super.onReceive(context, intent);
        }
    }

    public static void refreshAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        ComponentName provider = new ComponentName(context, InventoryWidget.class);
        int[] ids = manager.getAppWidgetIds(provider);
        if (ids.length > 0) manager.updateAppWidget(ids, createViews(context));
    }

    private static RemoteViews createViews(Context context) {
        InventoryStore store = new InventoryStore(context);
        Inventory inventory = store.widgetProduct();
        int quantity = inventory.quantity;
        int position = store.widgetPosition();
        int total = store.productCount();
        int percent = inventory.stockPercent();

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_inventory);
        views.setTextViewText(R.id.widget_product_name, inventory.name);
        views.setTextViewText(R.id.widget_category_meta, inventory.category + " · " + position + "/" + total);
        views.setTextViewText(R.id.widget_quantity, Integer.toString(quantity));

        int statusColor;
        int quantityColor;
        String statusText;
        if (inventory.isOutOfStock()) {
            statusColor = context.getColor(R.color.widget_empty);
            quantityColor = context.getColor(R.color.widget_empty);
            statusText = inventory.statusSymbol() + " " + inventory.statusLabel();
            views.setViewVisibility(R.id.widget_bar_ok, View.GONE);
            views.setViewVisibility(R.id.widget_bar_low, View.GONE);
            views.setViewVisibility(R.id.widget_bar_empty, View.VISIBLE);
            views.setProgressBar(R.id.widget_bar_empty, 100, 0, false);
        } else if (inventory.isLowStock()) {
            statusColor = context.getColor(R.color.widget_low);
            quantityColor = context.getColor(R.color.widget_low);
            statusText = inventory.statusSymbol() + " " + inventory.statusLabel() + " · Mín. " + inventory.minimum;
            views.setViewVisibility(R.id.widget_bar_ok, View.GONE);
            views.setViewVisibility(R.id.widget_bar_low, View.VISIBLE);
            views.setViewVisibility(R.id.widget_bar_empty, View.GONE);
            views.setProgressBar(R.id.widget_bar_low, 100, percent, false);
        } else {
            statusColor = context.getColor(R.color.widget_ok);
            quantityColor = context.getColor(R.color.widget_text);
            statusText = inventory.statusSymbol() + " " + inventory.statusLabel() + " · Mín. " + inventory.minimum;
            views.setViewVisibility(R.id.widget_bar_ok, View.VISIBLE);
            views.setViewVisibility(R.id.widget_bar_low, View.GONE);
            views.setViewVisibility(R.id.widget_bar_empty, View.GONE);
            views.setProgressBar(R.id.widget_bar_ok, 100, percent, false);
        }

        views.setTextColor(R.id.widget_quantity, quantityColor);
        views.setTextViewText(R.id.widget_status, statusText);
        views.setTextColor(R.id.widget_status, statusColor);

        views.setBoolean(R.id.widget_remove, "setEnabled", quantity > 0);
        views.setBoolean(R.id.widget_add, "setEnabled", quantity < Inventory.MAXIMUM);
        views.setBoolean(R.id.widget_add_five, "setEnabled", quantity < Inventory.MAXIMUM);
        views.setBoolean(R.id.widget_prev, "setEnabled", total > 1);
        views.setBoolean(R.id.widget_next, "setEnabled", total > 1);

        views.setOnClickPendingIntent(R.id.widget_remove, action(context, REMOVE_ONE, inventory.id, 10));
        views.setOnClickPendingIntent(R.id.widget_add, action(context, ADD_ONE, inventory.id, 11));
        views.setOnClickPendingIntent(R.id.widget_add_five, action(context, ADD_FIVE, inventory.id, 12));
        views.setOnClickPendingIntent(R.id.widget_prev, action(context, PREV_PRODUCT, inventory.id, 13));
        views.setOnClickPendingIntent(R.id.widget_next, action(context, NEXT_PRODUCT, inventory.id, 14));

        Intent open = new Intent(context, MainActivity.class);
        open.setData(productUri(inventory.id));
        open.putExtra(MainActivity.OPEN_PRODUCT, inventory.id);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openIntent = PendingIntent.getActivity(context, 20, open, FLAGS);
        views.setOnClickPendingIntent(R.id.widget_heading, openIntent);
        views.setOnClickPendingIntent(R.id.widget_body_open, openIntent);
        return views;
    }

    private static PendingIntent action(Context context, String action, String id, int requestCode) {
        Intent intent = new Intent(context, InventoryWidget.class)
                .setAction(action)
                .setData(productUri(id + "/" + action))
                .putExtra(PRODUCT, id);
        return PendingIntent.getBroadcast(context, requestCode, intent, FLAGS);
    }

    private static Uri productUri(String path) {
        return new Uri.Builder().scheme("alacena").authority("product").appendEncodedPath(path).build();
    }
}
