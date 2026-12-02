package dev.devmall.runtime.service;

public interface SandboxPaymentService {
    boolean enabled();
    void settle(long order,long user,long amount);
}
