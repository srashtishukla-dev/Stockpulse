package com.stockpulse.inventory;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class SampleProductSeeder implements ApplicationRunner {
    private final InventoryApplicationService service;

    public SampleProductSeeder(InventoryApplicationService service) {
        this.service = service;
    }

    @Override
    public void run(ApplicationArguments args) {
        service.seedSampleProductsIfEmpty();
    }
}
