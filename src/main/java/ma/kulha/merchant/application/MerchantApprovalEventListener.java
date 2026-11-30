package ma.kulha.merchant.application;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class MerchantApprovalEventListener {

    private final MerchantStatusEventHub statusEvents;

    MerchantApprovalEventListener(MerchantStatusEventHub statusEvents) {
        this.statusEvents = statusEvents;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApproved(MerchantApproved event) {
        statusEvents.publishApproved(event.ownerUserId(), event.merchantId());
    }
}
