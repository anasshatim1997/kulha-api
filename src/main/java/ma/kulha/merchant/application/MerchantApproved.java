package ma.kulha.merchant.application;

import java.util.UUID;

public record MerchantApproved(UUID ownerUserId, UUID merchantId) { }
