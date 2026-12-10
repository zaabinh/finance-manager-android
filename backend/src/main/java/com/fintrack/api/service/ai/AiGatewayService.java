package com.fintrack.api.service.ai;

import com.fintrack.api.dto.request.ai.ChatMessageRequest;
import com.fintrack.api.dto.request.ai.VoiceExtractRequest;
import com.fintrack.api.dto.response.ai.ChatMessageResponse;
import com.fintrack.api.dto.response.ai.ReceiptExtractResponse;
import com.fintrack.api.dto.response.ai.TransactionDraft;
import com.fintrack.api.dto.response.ai.VoiceExtractResponse;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.exception.ErrorCode;
import com.fintrack.api.exception.RetryAfterException;
import com.fintrack.api.service.ai.AiServiceClient.Context;
import com.fintrack.api.service.ai.DraftResolver.Named;
import com.fintrack.api.service.auth.RateLimitingService;
import com.fintrack.api.service.category.CategoryService;
import com.fintrack.api.service.finance.FinanceSupport;
import com.fintrack.api.service.wallet.WalletService;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** availability → quota → input → user context → ai-service → resolve + validate (ARCHITECTURE §2). Never writes data. */
@Service
@Profile("!test")
public class AiGatewayService {
    /** User snapshot shared by context building and draft resolution. */
    public record Refs(ZoneId zone, Instant now, List<Named> wallets, List<Named> categories, Context context) {}

    private static final Duration TEN_MINUTES = Duration.ofMinutes(10), DAY = Duration.ofDays(1);
    // shortcut: editing a draft by chat follow-up is off for the MVP (drafts are completed in the review form);
    // set true to forward the client's pendingDraft again once Android supports it.
    static final boolean CHAT_FOLLOW_UP_EDIT = false;
    private static final String UUID_PATTERN = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";

    private final AiServiceClient client;
    private final ChatToolExecutor chat;
    private final RateLimitingService limits;
    private final FinanceSupport finance;
    private final WalletService wallets;
    private final CategoryService categories;
    private final Clock clock;
    private final AiUsageService usage;

    public AiGatewayService( AiServiceClient client, ChatToolExecutor chat, RateLimitingService limits, FinanceSupport finance,
    WalletService wallets, CategoryService categories, Clock clock, AiUsageService usage) {
        this.client = client; this.chat = chat; this.limits = limits; this.finance = finance; this.wallets = wallets;
        this.categories = categories; this.clock = clock; this.usage = usage;}

        public VoiceExtractResponse voice(
        UUID user, String requestId, VoiceExtractRequest body) {

    return usage.track(
        AiUsageService.Feature.VOICE,
        () -> processVoice(user, requestId, body),
        response -> response.draft() != null
    );
}

public ReceiptExtractResponse receipt(
        UUID user, String requestId, MultipartFile image) {

    return usage.track(
        AiUsageService.Feature.OCR,
        () -> processReceipt(user, requestId, image),
        response -> response.draft() != null
    );
}

public ChatMessageResponse chat(
        UUID user, String requestId, ChatMessageRequest body) {

    return usage.track(
        AiUsageService.Feature.CHAT,
        () -> processChat(user, requestId, body),
        response -> response.draft() != null
            || (response.answer() != null
                && !response.answer().isBlank())
    );
}

    private VoiceExtractResponse processVoice( UUID user, String requestId, VoiceExtractRequest body) {
        client.requireAvailable();
        quota(user, "ai-voice", 30, TEN_MINUTES);
        String transcript = text(body.transcript(), 500, "transcript");
        List<String> alternatives = new ArrayList<>();
        if (body.alternatives() != null) {
            if (body.alternatives().size() > 3) throw invalid("alternatives có tối đa 3 phần tử");
            for (String alternative : body.alternatives())
                if (alternative != null && !alternative.isBlank()) alternatives.add(text(alternative, 500, "alternatives"));
        }
        Refs refs = refs(user);
        var raw = client.voice(requestId, transcript, alternatives, refs.context());
        var warnings = warnings(raw.warnings(), raw.draft());
        return new VoiceExtractResponse(resolve(raw.draft(), refs, "VOICE"), List.copyOf(warnings), raw.model(), raw.promptVersion());
    }

    private ReceiptExtractResponse processReceipt( UUID user, String requestId, MultipartFile image) {
        client.requireAvailable();
        quota(user, "ai-receipt-day", 50, DAY);
        quota(user, "ai-receipt", 10, TEN_MINUTES);
        byte[] bytes;
        try { bytes = image == null ? null : image.getBytes(); }
        catch (IOException unreadable) { throw invalid("Không đọc được ảnh"); }
        var valid = ReceiptImageValidator.validate(bytes);
        Refs refs = refs(user);
        var raw = client.receipt(requestId, valid, refs.context());
        var receipt = raw.receipt();
        if (receipt == null) throw AiServiceClient.failure(ErrorCode.AI_BAD_OUTPUT);
        var warnings = warnings(raw.warnings(), raw.draft());
        TransactionDraft draft = raw.draft();
        String document = receipt.documentType();
        // AI_CONTRACT §3.2: only paid receipts/transfer slips with a valid total become drafts.
        if (!"RECEIPT".equals(document) && !"TRANSFER_SLIP".equals(document)) {
            draft = null;
            if ("UNREADABLE".equals(document)) warnings.add("UNREADABLE");
            else if ("OTHER".equals(document)) warnings.add("NOT_A_RECEIPT");
        } else if ("UNPAID".equals(receipt.paymentStatus())) {
            draft = null;
            warnings.add("UNPAID_DOCUMENT");
        } else if (receipt.totalMinor() == null || receipt.totalMinor() < 1 || receipt.totalMinor() > FinanceSupport.MAX_MONEY) {
            draft = null;
        }
        if (draft != null && (draft.hints() == null || draft.hints().date() == null) && receipt.transactionDate() != null) {
            var hints = draft.hints() == null ? new TransactionDraft.Hints(null, null, null, null) : draft.hints();
            draft = withHints(draft, new TransactionDraft.Hints(hints.wallet(), hints.destinationWallet(), hints.category(),
                    receipt.transactionDate()));
        }
        return new ReceiptExtractResponse(receipt, resolve(draft, refs, "RECEIPT"), List.copyOf(warnings),
                raw.model(), raw.promptVersion());
    }

    private ChatMessageResponse processChat( UUID user, String requestId, ChatMessageRequest body) {
        client.requireAvailable();
        quota(user, "ai-chat-day", 200, DAY);
        quota(user, "ai-chat", 30, TEN_MINUTES);
        String message = text(body.message(), 1000, "message");
        String conversationId = body.conversationId() == null ? UUID.randomUUID().toString()
                : body.conversationId().matches(UUID_PATTERN) ? body.conversationId().toLowerCase(java.util.Locale.ROOT)
                : null;
        if (conversationId == null) throw invalid("conversationId phải là UUID");
        // The client's pendingDraft is only context for the model: its IDs and timestamp are dropped, never trusted.
        TransactionDraft pending = !CHAT_FOLLOW_UP_EDIT || body.pendingDraft() == null ? null : raw(body.pendingDraft());
        return chat.run(user, requestId, conversationId, message, pending, refs(user));
    }

    Refs refs(UUID user) {
        ZoneId zone = finance.zone(user);
        Instant now = clock.instant();
        var walletRefs = wallets.list(user, "ACTIVE").stream()
                .map(w -> new Named(w.walletId(), w.name(), w.walletType())).toList();
        var categoryRefs = categories.list(user, "ACTIVE", null).stream()
                .map(c -> new Named(c.categoryId(), c.name(), c.categoryType())).toList();
        var context = new Context(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(now.truncatedTo(ChronoUnit.SECONDS).atZone(zone)),
                zone.getId(), "vi-VN",
                walletRefs.stream().map(w -> new Context.Ref(w.name(), w.type())).toList(),
                categoryRefs.stream().map(c -> new Context.Ref(c.name(), c.type())).toList());
        return new Refs(zone, now, walletRefs, categoryRefs, context);
    }

    private static TransactionDraft resolve(TransactionDraft raw, Refs refs, String source) {
        return raw == null ? null : DraftResolver.resolve(raw, refs.wallets(), refs.categories(), refs.zone(), refs.now(), source);
    }

    private static TransactionDraft raw(TransactionDraft d) {
        return new TransactionDraft(d.type(), d.amountMinor(), d.currency(), d.note(), d.payee(), null, null, null, null,
                d.hints(), d.missingFields(), d.uncertainFields(), d.source());
    }

    private static TransactionDraft withHints(TransactionDraft d, TransactionDraft.Hints hints) {
        return new TransactionDraft(d.type(), d.amountMinor(), d.currency(), d.note(), d.payee(), d.occurredAt(),
                d.walletId(), d.destinationWalletId(), d.categoryId(), hints, d.missingFields(), d.uncertainFields(), d.source());
    }

    private static Set<String> warnings(List<String> fromService, TransactionDraft raw) {
        Set<String> warnings = new LinkedHashSet<>();
        if (fromService != null) fromService.stream().filter(w -> w != null && !w.isBlank()).forEach(warnings::add);
        if (raw != null && raw.currency() != null && !"VND".equals(raw.currency())) warnings.add("UNSUPPORTED_CURRENCY");
        return warnings;
    }

    /**
     * AI quotas (AI_CONTRACT §5). Retry-After is the window length: an upper bound, since the limiter does not expose
     * when its fixed window started. A full Redis-down fallback is reported as AI_UNAVAILABLE, not an auth error.
     */
    private void quota(UUID user, String scope, int limit, Duration window) {
        try {
            limits.checkAndRecord(scope, user.toString(), limit, window, ErrorCode.AI_RATE_LIMITED);
        } catch (AppException error) {
            if (error.getErrorCode() == ErrorCode.AI_RATE_LIMITED)
                throw new RetryAfterException(ErrorCode.AI_RATE_LIMITED, "Bạn đã dùng hết lượt AI, vui lòng thử lại sau",
                        window.toSeconds());
            if (error.getErrorCode() == ErrorCode.AUTH_RATE_LIMIT_UNAVAILABLE)
                throw AiServiceClient.failure(ErrorCode.AI_UNAVAILABLE);
            throw error;
        }
    }

    private static String text(String value, int max, String field) {
        String trimmed = value == null ? "" : value.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        if (length < 1 || length > max) throw invalid(field + " phải có từ 1 đến " + max + " ký tự");
        return trimmed;
    }

    private static AppException invalid(String message) {
        return new AppException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, message);
    }
}
