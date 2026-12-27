package com.dailymarket.catalog.controller;

/**
 * Staff permission keys the prototype's roles use (token {@code perms} claim → authorities; "*" = everything).
 * Catalogue management needs "catalog"; photo uploads also serve banners, so "marketing" may upload too.
 */
final class Permissions {

    private Permissions() {}

    static final String CAN_CATALOG = "hasRole('ADMIN') and (hasAuthority('catalog') or hasAuthority('*'))";
    static final String CAN_UPLOAD = "hasRole('ADMIN') and (hasAuthority('catalog') or hasAuthority('marketing') or hasAuthority('*'))";
}
