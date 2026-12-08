package com.cloudxmc.cloudteam.api;

/** Immutable selected profession snapshot. */
public record ProfessionData(String id, String name, int level, long experience) { }
