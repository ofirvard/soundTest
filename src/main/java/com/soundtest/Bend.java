package com.soundtest;

/** How far a hole's pitch is bent down from its unbent blow/draw note. */
enum Bend {
    NONE(""),
    HALF_STEP("'"),
    WHOLE_STEP("\""),
    STEP_AND_A_HALF("\"'");

    private final String symbol;

    Bend(String symbol) {
        this.symbol = symbol;
    }

    @Override
    public String toString() {
        return symbol;
    }
}
