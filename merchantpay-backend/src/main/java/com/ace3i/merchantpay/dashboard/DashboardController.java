package com.ace3i.merchantpay.dashboard;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ace3i.merchantpay.common.Actor;
import com.ace3i.merchantpay.payment.PaymentDtos.TransactionResponse;
import com.ace3i.merchantpay.payment.PaymentRequest;
import com.ace3i.merchantpay.payment.PaymentRequest.PaymentRequestRepository;
import com.ace3i.merchantpay.payment.PaymentTransaction;
import com.ace3i.merchantpay.payment.PaymentTransaction.PaymentTransactionRepository;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1/dashboard")
@Tag(name = "Tableau de bord")
public class DashboardController {

    /** Fuseau du Togo (UTC+0, sans heure d'été). */
    private static final ZoneId LOME = ZoneId.of("Africa/Lome");

    public record DayPoint(LocalDate date, long amount, long count) {
    }

    public record DashboardSummary(long confirmedTotal, long confirmedToday, long confirmedLast7Days,
            long transactionCount, long averageTicket, long totalFees, Map<PaymentRequest.Status, Long> requestsByStatus,
            List<DayPoint> last7Days, List<TransactionResponse> latestTransactions) {
    }

    private final PaymentTransactionRepository transactions;
    private final PaymentRequestRepository requests;

    public DashboardController(PaymentTransactionRepository transactions, PaymentRequestRepository requests) {
        this.transactions = transactions;
        this.requests = requests;
    }

    @GetMapping("/summary")
    @Transactional(readOnly = true)
    @Operation(summary = "Indicateurs du marchand : encaissé, en attente, échoué, 7 derniers jours")
    public DashboardSummary summary(@AuthenticationPrincipal Jwt jwt) {
        UUID m = Actor.from(jwt).requireMerchant();
        LocalDate today = LocalDate.now(LOME);
        Instant startOfToday = today.atStartOfDay(LOME).toInstant();
        Instant start7 = today.minusDays(6).atStartOfDay(LOME).toInstant();

        Map<LocalDate, long[]> byDay = new LinkedHashMap<>();
        for (int i = 6; i >= 0; i--) {
            byDay.put(today.minusDays(i), new long[2]);
        }
        long last7 = 0;
        for (PaymentTransaction t : transactions.findByMerchantIdAndConfirmedAtAfterOrderByConfirmedAtAsc(m, start7)) {
            long[] agg = byDay.get(LocalDate.ofInstant(t.getConfirmedAt(), LOME));
            if (agg != null) {
                agg[0] += t.getAmount();
                agg[1]++;
                last7 += t.getAmount();
            }
        }
        List<DayPoint> series = new ArrayList<>();
        byDay.forEach((d, agg) -> series.add(new DayPoint(d, agg[0], agg[1])));

        Map<PaymentRequest.Status, Long> byStatus = new EnumMap<>(PaymentRequest.Status.class);
        for (PaymentRequest.Status s : PaymentRequest.Status.values()) {
            byStatus.put(s, 0L);
        }
        for (Object[] row : requests.countByStatus(m)) {
            byStatus.put((PaymentRequest.Status) row[0], (Long) row[1]);
        }

        long total = transactions.totalAmount(m);
        long count = transactions.countByMerchantId(m);
        List<TransactionResponse> latest = transactions.findByMerchantIdOrderByConfirmedAtDesc(m, PageRequest.of(0, 5))
                .stream().map(TransactionResponse::of).toList();
        return new DashboardSummary(total, transactions.totalAmountSince(m, startOfToday), last7, count,
                count == 0 ? 0 : total / count, transactions.totalFees(m), byStatus, series, latest);
    }
}
