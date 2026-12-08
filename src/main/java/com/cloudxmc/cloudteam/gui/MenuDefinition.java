package com.cloudxmc.cloudteam.gui;

import java.util.Map;

public record MenuDefinition(
        String key,
        String title,
        int size,
        MenuFiller filler,
        MenuSounds sounds,
        Map<Integer, MenuItemDefinition> itemsBySlot
) {
}
