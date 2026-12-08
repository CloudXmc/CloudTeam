package com.cloudxmc.cloudteam.gui;

import com.cloudxmc.cloudteam.model.ProfessionType;
import com.cloudxmc.cloudteam.model.TeamBrowseFilter;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerMenuState {

    private volatile ProfessionType pendingProfession;
    private volatile int pendingCapacity;
    private volatile String pendingTeamName;
    private volatile Instant creationExpiresAt;
    private volatile Instant inputExpiresAt;
    private volatile InputMode inputMode = InputMode.NONE;
    private volatile PendingAction pendingAction = PendingAction.NONE;
    private volatile UUID pendingTargetUuid;
    private volatile String pendingTargetName;
    private volatile String pendingLogoData;
    private volatile String pendingLogoName;
    private volatile boolean logoPreviewSet;
    private volatile TeamBrowseFilter teamBrowseFilter = TeamBrowseFilter.ALL;
    private volatile UUID pendingJoinTeamId;
    private volatile String pendingJoinTeamName;
    private volatile UUID pendingInvitationId;
    private final Map<String, Integer> pageIndexes = new ConcurrentHashMap<>();
    private final MenuNavigation navigation = new MenuNavigation();

    public MenuNavigation navigation() {
        return navigation;
    }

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

    public PendingAction pendingAction() {
        return pendingAction;
    }

    public void pendingAction(PendingAction action) {
        this.pendingAction = action;
    }

    public UUID pendingTargetUuid() {
        return pendingTargetUuid;
    }

    public String pendingTargetName() {
        return pendingTargetName;
    }

    public void pendingTarget(UUID uuid, String name) {
        this.pendingTargetUuid = uuid;
        this.pendingTargetName = name;
    }

    public String pendingLogoData() {
        return pendingLogoData;
    }

    public String pendingLogoName() {
        return pendingLogoName;
    }

    public void pendingLogo(String data, String name) {
        this.pendingLogoData = data;
        this.pendingLogoName = name;
        this.logoPreviewSet = true;
    }

    public boolean logoPreviewSet() {
        return logoPreviewSet;
    }

    public void clearLogoPreview() {
        pendingLogoData = null;
        pendingLogoName = null;
        logoPreviewSet = false;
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
        pendingAction = PendingAction.NONE;
        pendingTargetUuid = null;
        pendingTargetName = null;
        pendingLogoData = null;
        pendingLogoName = null;
        logoPreviewSet = false;
        clearPendingJoin();
        clearInput();
    }

    public int page(String menuKey) {
        return Math.max(0, pageIndexes.getOrDefault(menuKey, 0));
    }

    public void page(String menuKey, int page) {
        if (page <= 0) pageIndexes.remove(menuKey);
        else pageIndexes.put(menuKey, page);
    }

    public TeamBrowseFilter teamBrowseFilter() {
        return teamBrowseFilter;
    }

    public void cycleTeamBrowseFilter() {
        teamBrowseFilter = teamBrowseFilter.next();
        pageIndexes.remove("main");
    }

    public UUID pendingJoinTeamId() {
        return pendingJoinTeamId;
    }

    public String pendingJoinTeamName() {
        return pendingJoinTeamName;
    }

    public void pendingJoin(UUID teamId, String teamName) {
        pendingJoinTeamId = teamId;
        pendingJoinTeamName = teamName;
    }

    public UUID pendingInvitationId() {
        return pendingInvitationId;
    }

    public void pendingInvitation(UUID invitationId) {
        pendingInvitationId = invitationId;
    }

    public void clearPendingJoin() {
        pendingJoinTeamId = null;
        pendingJoinTeamName = null;
        pendingInvitationId = null;
    }

    public enum InputMode {
        NONE,
        TEAM_NAME,
        TEAM_NOTICE,
        TEAM_DESCRIPTION,
        TEAM_RENAME
    }

    public enum PendingAction {
        NONE,
        CREATE_TEAM,
        TRANSFER,
        KICK,
        ABANDON_TASK,
        LEAVE,
        DISBAND
    }
}
