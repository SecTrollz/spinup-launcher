package io.spinup;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Reads the same policy format as the CLI. Malformed input is an error. */
public final class Workloads {
    public final String id;
    public String image;
    public final List<List<String>> allow = new ArrayList<>();

    private Workloads(String id) { this.id = id; }

    public static List<Workloads> parse(String text) {
        List<Workloads> all = new ArrayList<>();
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.matches("\\[workload [A-Za-z0-9._-]{1,64}\\]")) {
                all.add(new Workloads(line.substring(10, line.length() - 1)));
                continue;
            }
            int eq = line.indexOf('=');
            if (eq < 0 || all.isEmpty()) throw new IllegalArgumentException("bad config line: " + line);
            Workloads w = all.get(all.size() - 1);
            String key = line.substring(0, eq).trim();
            String value = line.substring(eq + 1).trim();
            if (key.equals("image") && w.image == null
                    && value.matches("[A-Za-z0-9][A-Za-z0-9./:_-]*@sha256:[0-9a-f]{64}")) {
                w.image = value;
            } else if (key.equals("allow") && !value.isEmpty()) {
                w.allow.add(Arrays.asList(value.split("\\s+")));
            } else {
                throw new IllegalArgumentException("bad config line: " + line);
            }
        }
        for (Workloads w : all) {
            if (w.image == null || w.allow.isEmpty()) throw new IllegalArgumentException("incomplete workload " + w.id);
        }
        if (all.isEmpty()) throw new IllegalArgumentException("no workloads");
        return all;
    }
}
