package com.cloudxmc.cloudteam.gui;

/**
 * 一份独立菜单的完整音效集合。
 */
public record MenuSounds(
        MenuSound open,
        MenuSound click,
        MenuSound success,
        MenuSound error,
        MenuSound page,
        MenuSound close
) {

    public static MenuSounds defaults() {
        return new MenuSounds(
                MenuSound.parse("BLOCK_NOTE_BLOCK_PLING:0.55:1.35"),
                MenuSound.parse("UI_BUTTON_CLICK:0.55:1.2"),
                MenuSound.parse("ENTITY_EXPERIENCE_ORB_PICKUP:0.55:1.35"),
                MenuSound.parse("BLOCK_ANVIL_LAND:0.35:1.55"),
                MenuSound.parse("ITEM_BOOK_PAGE_TURN:0.7:1.2"),
                MenuSound.parse("UI_BUTTON_CLICK:0.45:0.9"));
    }
}
