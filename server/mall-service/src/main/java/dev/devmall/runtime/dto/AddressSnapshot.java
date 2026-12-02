package dev.devmall.runtime.dto;

/** Encrypted address fields shared across account and order workflows. */
public record AddressSnapshot(long id, byte[] recipient, byte[] phone, byte[] address, String version) {}
