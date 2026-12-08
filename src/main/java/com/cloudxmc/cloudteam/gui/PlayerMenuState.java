package com.cloudxmc.cloudteam.gui;

import com.cloudxmc.cloudteam.model.ProfessionType;

import java.time.Instant;

public final class PlayerMenuState {

    private volatile ProfessionType pendingProfession;
    private volatile int pendingCapacity;
    private volatile String pendingTeamName;
    private volatile Instant creationExpiresAt;
    private volatile Instant inputExpiresAt;
    private volatile InputMode inputMode = InputMode.NONE;

    public ProfessionType pendingProfession() {
        return pendingProfession;
    }

    public void pendingProfession(ProfessionType profession) {
        this.pendingProfession = profession;
    }

    public int pendingCapacity() {
        return pendingCapacity;
    }

    public void pendingCapacity(int capacity) {
        this.pendingCapacity = capacity;
    }

    public String pendingTeamName() {
        return pendingTeamName;
    }

    public void pendingTeamName(String name) {
        this.pendingTeamName = name;
    }

    public void creationExpiresAt(Instant instant) {
        this.creationExpiresAt = instant;
    }

    public boolean creationExpired() {
        return creationExpiresAt == null || Instant.now().isAfter(creationExpiresAt);
    }

    public InputMode inputMode() {
        return inputMode;
    }

    public void inputMode(InputMode mode) {
        this.inputMode = mode;
        this.inputExpiresAt = mode == InputMode.NONE ? null : Instant.now().plusSeconds(60);
    }

    public boolean inputExpired() {
        return inputExpiresAt == null || Instant.now().isAfter(inputExpiresAt);
    }

    public void clearInput() {
        inputMode = InputMode.NONE;
        inputExpiresAt = null;
    }

    public void clearCreation() {
        pendingCapacity = 0;
        pendingTeamName = null;
        creationExpiresAt = null;
        clearInput();
    }

    public enum InputMode {
        NONE,
        TEAM_NAME
    }
}
