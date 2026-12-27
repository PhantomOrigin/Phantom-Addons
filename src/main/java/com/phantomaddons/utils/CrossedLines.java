package com.phantomaddons.utils;

public final class CrossedLines {

    private CrossedLines() {}

    public static String strike(String line) {
        int start = 0;
        while (start < line.length() && line.charAt(start) == ' ') start++;
        return line.substring(0, start) + "§m" + line.substring(start).replaceAll("(§[0-9a-fr])", "$1§m");
    }
}
