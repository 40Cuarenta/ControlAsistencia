package edu.espe.alacena.model;

public final class Inventory {
    public static final int MAXIMUM = 9999;

    public final String id;
    public final String name;
    public final String category;
    public final int quantity;
    public final int minimum;

    public Inventory(String id, String name, String category, int quantity, int minimum) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.quantity = quantity;
        this.minimum = minimum;
    }

    public boolean isOutOfStock() {
        return quantity == 0;
    }

    public boolean isLowStock() {
        return quantity > 0 && quantity <= minimum;
    }

    public boolean needsStock() {
        return quantity == 0 || quantity <= minimum;
    }

    public String statusLabel() {
        if (isOutOfStock()) return "Agotado";
        if (isLowStock()) return "Bajo";
        return "Suficiente";
    }

    public String statusSymbol() {
        if (isOutOfStock()) return "✕";
        if (isLowStock()) return "▲";
        return "✓";
    }

    public int stockPercent() {
        if (quantity <= 0) return 0;
        int target = Math.max(minimum * 2, 10);
        int percent = Math.round((quantity * 100f) / target);
        return Math.min(100, Math.max(4, percent));
    }

    public Inventory adjust(int difference) {
        if (difference < -quantity) {
            throw new IllegalArgumentException("Solo hay " + quantity + " unidades disponibles.");
        }
        if (difference > MAXIMUM - quantity) {
            throw new IllegalArgumentException("El máximo es " + MAXIMUM + " unidades.");
        }
        return new Inventory(id, name, category, quantity + difference, minimum);
    }
}
