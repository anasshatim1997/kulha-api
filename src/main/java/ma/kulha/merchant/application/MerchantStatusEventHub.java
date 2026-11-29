package ma.kulha.merchant.application;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import ma.kulha.merchant.domain.model.MerchantStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Component
public class MerchantStatusEventHub {

    private final ConcurrentHashMap<UUID, Set<SseEmitter>> subscribers = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID ownerUserId, UUID merchantId, String status) {
        SseEmitter emitter = new SseEmitter(0L);
        Set<SseEmitter> ownerSubscribers = subscribers.computeIfAbsent(ownerUserId, ignored -> new CopyOnWriteArraySet<>());
        ownerSubscribers.add(emitter);
        emitter.onCompletion(() -> remove(ownerUserId, emitter));
        emitter.onTimeout(() -> remove(ownerUserId, emitter));
        emitter.onError(error -> remove(ownerUserId, emitter));
        send(emitter, merchantId, status);
        return emitter;
    }

    public void publishApproved(UUID ownerUserId, UUID merchantId) {
        Set<SseEmitter> ownerSubscribers = subscribers.get(ownerUserId);
        if (ownerSubscribers == null) return;
        for (SseEmitter emitter : ownerSubscribers) {
            send(emitter, merchantId, MerchantStatus.APPROVED.name());
        }
    }

    private void send(SseEmitter emitter, UUID merchantId, String status) {
        try {
            emitter.send(SseEmitter.event()
                    .name("merchant-status")
                    .data(new MerchantStatusMessage(merchantId, status)));
        } catch (IOException | IllegalStateException error) {
            emitter.completeWithError(error);
        }
    }

    private void remove(UUID ownerUserId, SseEmitter emitter) {
        Set<SseEmitter> ownerSubscribers = subscribers.get(ownerUserId);
        if (ownerSubscribers == null) return;
        ownerSubscribers.remove(emitter);
        if (ownerSubscribers.isEmpty()) subscribers.remove(ownerUserId, ownerSubscribers);
    }

    public record MerchantStatusMessage(UUID merchantId, String status) { }
}
