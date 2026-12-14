package io.github.kaikrmen.ledger.demo;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** The local run makes up its keys, so it has to tell you what they are. */
@Component
@Profile("demo")
class DemoKeysNotice {

    private final String message;

    DemoKeysNotice(
            @Value("${ledger.keys.write}") String writeKey,
            @Value("${ledger.keys.read}") String readKey,
            @Value("${ledger.keys.cron}") String cronSecret) {
        message = "%nLocal demo keys, new at every start:%n  write  %s%n  read   %s%n  cron   %s%n"
                .formatted(writeKey, readKey, cronSecret);
    }

    @EventListener(ApplicationReadyEvent.class)
    void print() {
        System.out.println(message);
    }
}
