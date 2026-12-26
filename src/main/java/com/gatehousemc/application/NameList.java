package com.gatehousemc.application;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Player names from the config, where * stands for any characters. Upper and lower case are the same. */
public final class NameList {
    private final Pattern pattern;

    public NameList(List<String> names) {
        pattern = names.isEmpty() ? null : Pattern.compile(names.stream()
                .map(name -> name.lines().findFirst().orElse("").replaceAll("[^*]+", "\\\\Q$0\\\\E").replaceAll("\\*+", ".*"))
                .collect(Collectors.joining("|")), Pattern.CASE_INSENSITIVE);
    }

    public boolean contains(String name) {
        return pattern != null && pattern.matcher(name).matches();
    }
}
