package edu.espe.alacena.model;

public final class Movement {
    public final String product;
    public final int difference;
    public final int balance;
    public final long time;
    public final String source;

    public Movement(String product, int difference, int balance, long time, String source) {
        this.product = product;
        this.difference = difference;
        this.balance = balance;
        this.time = time;
        this.source = source;
    }
}
