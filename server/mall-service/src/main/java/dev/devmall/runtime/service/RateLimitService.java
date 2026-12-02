package dev.devmall.runtime.service;

public interface RateLimitService {
    void hit(String purpose,String scope,int max,int seconds);
    void mayLogin(String identity);
    void loginFailure(String identity);
    void health();
}
