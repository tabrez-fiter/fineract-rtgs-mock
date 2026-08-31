/**
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package com.axian.fineract.payment.rtgs.service;

import com.axian.fineract.payment.rtgs.data.AtsSimulationMode;
import com.axian.fineract.payment.rtgs.data.AtsSimulationTrace;
import com.axian.fineract.payment.rtgs.data.R3ReconciliationItem;
import com.axian.fineract.payment.rtgs.data.R3ReconciliationResult;
import com.axian.fineract.payment.rtgs.data.R3ReconciliationRun;
import com.axian.fineract.payment.rtgs.data.RtgsInboundItem;
import com.axian.fineract.payment.rtgs.data.RtgsInboundMatchStatus;
import com.axian.fineract.payment.rtgs.data.RtgsInboundRequest;
import com.axian.fineract.payment.rtgs.data.RtgsJournalLink;
import com.axian.fineract.payment.rtgs.data.RtgsPayment;
import com.axian.fineract.payment.rtgs.data.RtgsPaymentAuditEntry;
import com.axian.fineract.payment.rtgs.data.RtgsPaymentRequest;
import com.axian.fineract.payment.rtgs.data.RtgsPaymentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

@Service
public class InMemoryAxianRtgsService implements AxianRtgsService {

    private static final String OUTBOUND_HOLDING_ALIAS = "Outbound RTGS Holding Account (BRD: Payments-Outbound Suspense; WS2: Blocked Funds Liability)";
    private static final String INBOUND_SUSPENSE_ALIAS = "Inbound RTGS Suspense Account";
    private static final String CENTRAL_BANK_NOSTRO = "Central-Bank Nostro";

    private final AtomicLong paymentSequence = new AtomicLong(1);
    private final AtomicLong inboundSequence = new AtomicLong(1);
    private final AtomicLong r3Sequence = new AtomicLong(1);
    private final Map<Long, RtgsPayment> payments = new LinkedHashMap<>();
    private final Map<String, Long> transactionIdIndex = new LinkedHashMap<>();
    private final Map<Long, RtgsInboundItem> inboundItems = new LinkedHashMap<>();
    private final List<R3ReconciliationRun> r3Runs = new ArrayList<>();

    @Override
    public synchronized RtgsPayment createPayment(RtgsPaymentRequest request) {
        validatePaymentRequest(request);
        if (transactionIdIndex.containsKey(request.getTransactionId())) {
            throw new IllegalArgumentException("Duplicate RTGS transactionId is not allowed in the local PoC idempotency index.");
        }

        String now = now();
        RtgsPayment payment = RtgsPayment.builder().id(paymentSequence.getAndIncrement()).transactionId(request.getTransactionId())
                .sourceAccountId(request.getSourceAccountId()).debtorBic(request.getDebtorBic()).creditorName(request.getCreditorName())
                .creditorAccount(request.getCreditorAccount()).creditorBic(request.getCreditorBic()).creditorBank(request.getCreditorBank())
                .amount(request.getAmount()).currency(StringUtils.defaultIfBlank(request.getCurrency(), "KMF"))
                .chargeBearer(request.getChargeBearer()).remittanceInformation(request.getRemittanceInformation())
                .messageUserReference(request.getMessageUserReference()).priority(request.getPriority())
                .possibleDuplicate(Boolean.TRUE.equals(request.getPossibleDuplicate())).status(RtgsPaymentStatus.DRAFT)
                .maker(StringUtils.defaultIfBlank(request.getMaker(), "maker")).externalMode(defaultMode(request.getExternalMode()))
                .createdAt(now).updatedAt(now).build();
        audit(payment, "CREATE", null, RtgsPaymentStatus.DRAFT, payment.getMaker(), "RTGS draft created.");
        payments.put(payment.getId(), payment);
        transactionIdIndex.put(payment.getTransactionId(), payment.getId());
        return payment;
    }

    @Override
    public synchronized List<RtgsPayment> getPayments() {
        return List.copyOf(payments.values());
    }

    @Override
    public synchronized RtgsPayment getPayment(Long id) {
        return findPayment(id);
    }

    @Override
    public synchronized RtgsPayment submitPayment(Long id, String actor) {
        RtgsPayment payment = findPayment(id);
        requireStatus(payment, RtgsPaymentStatus.DRAFT);
        transition(payment, RtgsPaymentStatus.PENDING_APPROVAL, StringUtils.defaultIfBlank(actor, payment.getMaker()), "SUBMIT",
                "Validated and submitted for checker approval.");
        return payment;
    }

    @Override
    public synchronized RtgsPayment approvePayment(Long id, String actor) {
        RtgsPayment payment = findPayment(id);
        requireStatus(payment, RtgsPaymentStatus.PENDING_APPROVAL);
        String checker = StringUtils.defaultIfBlank(actor, "checker");
        if (Objects.equals(payment.getMaker(), checker)) {
            throw new IllegalArgumentException("RTGS checker must be different from maker for this PoC flow.");
        }
        payment.setChecker(checker);
        transition(payment, RtgsPaymentStatus.APPROVED, checker, "APPROVE", "Checker approved outbound RTGS payment.");
        transition(payment, RtgsPaymentStatus.POSTED, checker, "POST_STAGE_1",
                "Stage-1 Customer -> Outbound RTGS Holding accounting posted.");
        payment.getJournals().add(new RtgsJournalLink("STAGE_1_AFTER_APPROVAL", "Customer / Source Account", OUTBOUND_HOLDING_ALIAS,
                OUTBOUND_HOLDING_ALIAS, "RTGS-S1-" + payment.getId()));
        return payment;
    }

    @Override
    public synchronized RtgsPayment rejectPayment(Long id, String actor, String reason) {
        RtgsPayment payment = findPayment(id);
        requireStatus(payment, RtgsPaymentStatus.PENDING_APPROVAL);
        payment.setChecker(StringUtils.defaultIfBlank(actor, "checker"));
        payment.setRejectionReason(StringUtils.defaultIfBlank(reason, "Checker rejected payment."));
        transition(payment, RtgsPaymentStatus.REJECTED, payment.getChecker(), "REJECT", payment.getRejectionReason());
        return payment;
    }

    @Override
    public synchronized RtgsPayment simulateSubmit(Long id) {
        RtgsPayment payment = findPayment(id);
        requireStatus(payment, RtgsPaymentStatus.POSTED);
        payment.setAtsTrace(buildTrace(payment));
        payment.setExternalReference("ATS-MOCK-" + payment.getTransactionId());
        transition(payment, RtgsPaymentStatus.SUBMITTED, "ats-simulator", "SIMULATE_SUBMIT",
                "Payment handed to MockComorosRTGSAdapter. No production ATS+ network call was made.");
        return payment;
    }

    @Override
    public synchronized RtgsPayment simulateConfirmation(Long id) {
        RtgsPayment payment = findPayment(id);
        requireStatus(payment, RtgsPaymentStatus.SUBMITTED);
        payment.setConfirmationStatus("pacs.002 accepted - technical confirmation only");
        transition(payment, RtgsPaymentStatus.QUEUED, "ats-simulator", "SIMULATE_CONFIRMATION",
                "Technical confirmation received; holding account remains uncleared.");
        return payment;
    }

    @Override
    public synchronized RtgsPayment simulateSettlement(Long id) {
        RtgsPayment payment = findPayment(id);
        requireAnyStatus(payment, RtgsPaymentStatus.SUBMITTED, RtgsPaymentStatus.QUEUED);
        transition(payment, RtgsPaymentStatus.SETTLED, "ats-simulator", "SIMULATE_SETTLEMENT",
                "Simulated authoritative settlement finality received.");
        payment.getJournals().add(new RtgsJournalLink("STAGE_2_SETTLEMENT_FINALITY", OUTBOUND_HOLDING_ALIAS, CENTRAL_BANK_NOSTRO,
                OUTBOUND_HOLDING_ALIAS, "RTGS-S2-" + payment.getId()));
        transition(payment, RtgsPaymentStatus.COMPLETED, "ats-simulator", "COMPLETE", "RTGS payment completed after settlement posting.");
        return payment;
    }

    @Override
    public synchronized RtgsPayment simulateRejection(Long id, String reason) {
        RtgsPayment payment = findPayment(id);
        requireAnyStatus(payment, RtgsPaymentStatus.SUBMITTED, RtgsPaymentStatus.QUEUED);
        payment.setRejectionReason(StringUtils.defaultIfBlank(reason, "External explicit rejection."));
        transition(payment, RtgsPaymentStatus.REJECTED, "ats-simulator", "SIMULATE_REJECTION", payment.getRejectionReason());
        return payment;
    }

    @Override
    public synchronized RtgsPayment simulateTimeout(Long id) {
        RtgsPayment payment = findPayment(id);
        requireAnyStatus(payment, RtgsPaymentStatus.SUBMITTED, RtgsPaymentStatus.QUEUED);
        transition(payment, RtgsPaymentStatus.TIMEOUT_UNKNOWN, "ats-simulator", "SIMULATE_TIMEOUT",
                "Outcome unknown; automatic duplicate submission is blocked.");
        return payment;
    }

    @Override
    public synchronized RtgsInboundItem simulateInbound(RtgsInboundRequest request) {
        validateInboundRequest(request);
        boolean matched = request.getMatchedAccountId() != null;
        String now = now();
        RtgsInboundItem item = RtgsInboundItem.builder().id(inboundSequence.getAndIncrement())
                .externalReference(request.getExternalReference()).amount(request.getAmount())
                .currency(StringUtils.defaultIfBlank(request.getCurrency(), "KMF")).beneficiaryAccount(request.getBeneficiaryAccount())
                .matchedAccountId(request.getMatchedAccountId())
                .matchStatus(matched ? RtgsInboundMatchStatus.MATCHED : RtgsInboundMatchStatus.UNMATCHED)
                .suspenseStatus(matched ? "NOT_REQUIRED" : "OPEN").createdAt(now).matchedAt(matched ? now : null).build();
        if (matched) {
            item.getJournals().add(new RtgsJournalLink("INBOUND_MATCHED", CENTRAL_BANK_NOSTRO, "Beneficiary Account", null,
                    "RTGS-IN-MATCH-" + item.getId()));
        } else {
            item.getJournals().add(new RtgsJournalLink("INBOUND_UNMATCHED", CENTRAL_BANK_NOSTRO, INBOUND_SUSPENSE_ALIAS,
                    INBOUND_SUSPENSE_ALIAS, "RTGS-IN-SUSP-" + item.getId()));
        }
        inboundItems.put(item.getId(), item);
        return item;
    }

    @Override
    public synchronized RtgsInboundItem matchInbound(Long id, Long matchedAccountId, String actor) {
        RtgsInboundItem item = findInbound(id);
        if (item.getMatchStatus() == RtgsInboundMatchStatus.MATCHED || item.getMatchStatus() == RtgsInboundMatchStatus.MANUALLY_MATCHED) {
            throw new IllegalArgumentException("Inbound RTGS item is already matched.");
        }
        if (matchedAccountId == null) {
            throw new IllegalArgumentException("matchedAccountId is required for manual inbound matching.");
        }
        item.setMatchedAccountId(matchedAccountId);
        item.setMatchStatus(RtgsInboundMatchStatus.MANUALLY_MATCHED);
        item.setSuspenseStatus("CLEARED_BY_" + StringUtils.defaultIfBlank(actor, "operations"));
        item.setMatchedAt(now());
        item.getJournals().add(new RtgsJournalLink("INBOUND_MANUAL_MATCH", INBOUND_SUSPENSE_ALIAS, "Beneficiary Account",
                INBOUND_SUSPENSE_ALIAS, "RTGS-IN-MANUAL-" + item.getId()));
        return item;
    }

    @Override
    public synchronized R3ReconciliationRun runR3(LocalDate businessDate) {
        String started = now();
        List<R3ReconciliationItem> items = new ArrayList<>();
        settledPayments().forEach(payment -> items.add(toR3Item(payment)));
        inboundItems.values().stream().filter(item -> item.getMatchStatus() == RtgsInboundMatchStatus.UNMATCHED)
                .forEach(item -> items.add(R3ReconciliationItem.builder().externalReference(item.getExternalReference())
                        .externalAmount(item.getAmount()).result(R3ReconciliationResult.BREAK_MISSING_INTERNAL)
                        .breakReason("Inbound statement item remains in suspense.").owner("Clearing / Operations").build()));
        R3ReconciliationRun run = R3ReconciliationRun.builder().id(r3Sequence.getAndIncrement())
                .businessDate((businessDate == null ? LocalDate.now() : businessDate).toString()).status("COMPLETED").startedAt(started)
                .completedAt(now()).items(items).build();
        r3Runs.add(run);
        return run;
    }

    @Override
    public synchronized List<R3ReconciliationItem> getR3Breaks() {
        return r3Runs.stream().map(R3ReconciliationRun::getItems).flatMap(Collection::stream)
                .filter(item -> item.getResult() != R3ReconciliationResult.MATCHED).toList();
    }

    private List<RtgsPayment> settledPayments() {
        return payments.values().stream()
                .filter(payment -> payment.getStatus() == RtgsPaymentStatus.SETTLED || payment.getStatus() == RtgsPaymentStatus.COMPLETED)
                .toList();
    }

    private R3ReconciliationItem toR3Item(RtgsPayment payment) {
        if (StringUtils.isBlank(payment.getExternalReference())) {
            return R3ReconciliationItem.builder().internalPaymentId(payment.getId()).internalAmount(payment.getAmount())
                    .result(R3ReconciliationResult.BREAK_MISSING_EXTERNAL)
                    .breakReason("Internal settled RTGS has no central-bank reference.").owner("Reconciliation").build();
        }
        return R3ReconciliationItem.builder().internalPaymentId(payment.getId()).externalReference(payment.getExternalReference())
                .internalAmount(payment.getAmount()).externalAmount(payment.getAmount()).result(R3ReconciliationResult.MATCHED).build();
    }

    private AtsSimulationTrace buildTrace(RtgsPayment payment) {
        AtsSimulationMode mode = defaultMode(payment.getExternalMode());
        return AtsSimulationTrace.builder().mode(mode)
                .mockPayloadType(mode == AtsSimulationMode.API_PROPOSAL ? "pacs.008 JSON wrapper" : "encrypted file")
                .idempotencyKey(payment.getTransactionId()).timeoutMilliseconds(mode == AtsSimulationMode.API_PROPOSAL ? 5000 : null)
                .retryAttempts(mode == AtsSimulationMode.API_PROPOSAL ? 3 : null)
                .authenticationModel(
                        mode == AtsSimulationMode.API_PROPOSAL ? "mTLS + OAuth2 (simulated)" : "Comoros file encryption toggle (simulated)")
                .externalReference("ATS-MOCK-" + payment.getTransactionId())
                .validationWarning("External ATS+ production contract validation pending.").build();
    }

    private AtsSimulationMode defaultMode(AtsSimulationMode mode) {
        return mode == null ? AtsSimulationMode.API_PROPOSAL : mode;
    }

    private RtgsPayment findPayment(Long id) {
        RtgsPayment payment = payments.get(id);
        if (payment == null) {
            throw new IllegalArgumentException("RTGS payment not found: " + id);
        }
        return payment;
    }

    private RtgsInboundItem findInbound(Long id) {
        RtgsInboundItem item = inboundItems.get(id);
        if (item == null) {
            throw new IllegalArgumentException("Inbound RTGS item not found: " + id);
        }
        return item;
    }

    private void validatePaymentRequest(RtgsPaymentRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("RTGS payment request is required.");
        }
        requireText(request.getTransactionId(), "transactionId");
        requireText(request.getCreditorName(), "creditorName");
        requireText(request.getCreditorAccount(), "creditorAccount");
        requireText(request.getCreditorBic(), "creditorBic");
        if (request.getSourceAccountId() == null) {
            throw new IllegalArgumentException("sourceAccountId is required.");
        }
        if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero.");
        }
    }

    private void validateInboundRequest(RtgsInboundRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Inbound RTGS request is required.");
        }
        requireText(request.getExternalReference(), "externalReference");
        requireText(request.getBeneficiaryAccount(), "beneficiaryAccount");
        if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero.");
        }
    }

    private void requireText(String value, String parameter) {
        if (StringUtils.isBlank(value)) {
            throw new IllegalArgumentException(parameter + " is required.");
        }
    }

    private void requireStatus(RtgsPayment payment, RtgsPaymentStatus expected) {
        if (payment.getStatus() != expected) {
            throw new IllegalArgumentException("Expected RTGS payment status " + expected + " but was " + payment.getStatus() + ".");
        }
    }

    private void requireAnyStatus(RtgsPayment payment, RtgsPaymentStatus... expectedStatuses) {
        for (RtgsPaymentStatus expectedStatus : expectedStatuses) {
            if (payment.getStatus() == expectedStatus) {
                return;
            }
        }
        throw new IllegalArgumentException("RTGS payment status " + payment.getStatus() + " is not valid for this operation.");
    }

    private void transition(RtgsPayment payment, RtgsPaymentStatus newStatus, String actor, String eventType, String detail) {
        RtgsPaymentStatus oldStatus = payment.getStatus();
        payment.setStatus(newStatus);
        payment.setUpdatedAt(now());
        audit(payment, eventType, oldStatus, newStatus, actor, detail);
    }

    private void audit(RtgsPayment payment, String eventType, RtgsPaymentStatus oldStatus, RtgsPaymentStatus newStatus, String actor,
            String detail) {
        payment.getAudit().add(new RtgsPaymentAuditEntry(eventType, oldStatus, newStatus, actor, now(), detail));
    }

    private String now() {
        return OffsetDateTime.now().toString();
    }
}
