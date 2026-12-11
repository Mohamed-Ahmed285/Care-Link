package com.example.carelink.adapter;

import com.example.carelink.model.CommunityCenterRawRecord;

import java.util.ArrayList;
import java.util.List;

//Adapter pattern - ADAPTEE #2
//The legacy Community Center feed: one case per line, twelve fields separated by "|".

public class CommunityCenterFeed {

    private static final int FIELD_COUNT = 12;

    private final String text;

    public CommunityCenterFeed(String text) {
        this.text = text == null ? "" : text;
    }

    public List<String> lines() {
        List<String> lines = new ArrayList<>();
        for (String line : text.split("\\R")) {
            if (!line.isBlank() && !line.trim().startsWith("#")) {
                lines.add(line.trim());
            }
        }
        return lines;
    }

    public CommunityCenterRawRecord decode(String line) {
        String[] f = line.split("\\|", -1);
        if (f.length != FIELD_COUNT) {
            throw new IllegalArgumentException("Each Community Center record needs exactly " + FIELD_COUNT + " fields, but this one has " + f.length + ".");
        }
        for (int i = 0; i < f.length; i++) {
            f[i] = f[i].trim();
        }
        return new CommunityCenterRawRecord(f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7], f[8], f[9], f[10], f[11]);
    }
}
