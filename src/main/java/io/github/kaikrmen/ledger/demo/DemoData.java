package io.github.kaikrmen.ledger.demo;

import io.github.kaikrmen.ledger.core.Account;
import io.github.kaikrmen.ledger.core.Ledger;
import io.github.kaikrmen.ledger.core.NewTransfer;
import io.github.kaikrmen.ledger.core.Posting;
import io.github.kaikrmen.ledger.core.Transfer;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** A craft market that takes a fee on each sale. Goes through the ledger like any other client. */
@Component
@Order(2)
@ConditionalOnProperty(name = "ledger.seed-demo", havingValue = "true")
class DemoData implements ApplicationRunner {

    private final Ledger ledger;

    DemoData(Ledger ledger) {
        this.ledger = ledger;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        if (!ledger.accounts(1).isEmpty()) {
            return;
        }
        Account bank = ledger.openAccount("eur.bank", "Bank account", "EUR", true);
        Account buyers = ledger.openAccount("eur.buyers", "Buyer deposits", "EUR", false);
        Account pottery = ledger.openAccount("eur.seller.pottery", "Seller: Clay and Kiln", "EUR", false);
        Account prints = ledger.openAccount("eur.seller.prints", "Seller: Paper Lantern", "EUR", false);
        Account fees = ledger.openAccount("eur.fees", "Market fees", "EUR", false);
        Account yenBank = ledger.openAccount("jpy.bank", "Bank account, Japan", "JPY", true);
        Account yenBuyers = ledger.openAccount("jpy.buyers", "Buyer deposits, Japan", "JPY", false);
        Account yenSeller = ledger.openAccount("jpy.seller.paper", "Seller: Washi House", "JPY", false);

        post(1, "EUR", "Card payments received", move(bank, buyers, 48_250));
        post(2, "EUR", "Sale 1041: stoneware bowls, 10% fee", split(buyers, pottery, fees, 12_400, 1_240));
        post(3, "EUR", "Sale 1042: linocut print, 10% fee", split(buyers, prints, fees, 6_500, 650));
        Transfer mistake = post(4, "EUR", "Sale 1043: entered twice", split(buyers, prints, fees, 6_500, 650));
        post(5, "EUR", "Sale 1044: teapot, 10% fee", split(buyers, pottery, fees, 8_900, 890));
        ledger.reverse(mistake.id(), "demo-6");
        post(7, "EUR", "Weekly payout to Clay and Kiln", move(pottery, bank, 15_000));
        post(8, "JPY", "Card payments received, Japan", move(yenBank, yenBuyers, 32_000));
        post(9, "JPY", "Sale 2001: paper lamps", move(yenBuyers, yenSeller, 18_500));
    }

    private Transfer post(int number, String currency, String description, List<Posting> postings) {
        return ledger.post(new NewTransfer(description, currency, postings), "demo-" + number)
                .transfer();
    }

    private static List<Posting> move(Account from, Account to, long amount) {
        return List.of(new Posting(from.id(), -amount), new Posting(to.id(), amount));
    }

    private static List<Posting> split(Account from, Account seller, Account fees, long amount, long fee) {
        return List.of(
                new Posting(from.id(), -amount), new Posting(seller.id(), amount - fee), new Posting(fees.id(), fee));
    }
}
