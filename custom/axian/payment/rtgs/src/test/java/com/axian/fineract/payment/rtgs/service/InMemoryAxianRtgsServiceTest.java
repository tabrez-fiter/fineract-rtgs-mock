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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.axian.fineract.payment.rtgs.data.AtsSimulationMode;
import com.axian.fineract.payment.rtgs.data.R3ReconciliationResult;
import com.axian.fineract.payment.rtgs.data.R3ReconciliationRun;
import com.axian.fineract.payment.rtgs.data.RtgsInboundRequest;
import com.axian.fineract.payment.rtgs.data.RtgsPayment;
import com.axian.fineract.payment.rtgs.data.RtgsPaymentRequest;
import com.axian.fineract.payment.rtgs.data.RtgsPaymentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class InMemoryAxianRtgsServiceTest {

    private final InMemoryAxianRtgsService service = new InMemoryAxianRtgsService();

    @Test
    void confirmationQueuesPaymentWithoutClearingOutboundHolding() {
        RtgsPayment payment = createPayment("TX-1");

        service.submitPayment(payment.getId(), "maker-a");
        service.approvePayment(payment.getId(), "checker-a");
        service.simulateSubmit(payment.getId());
        RtgsPayment confirmed = service.simulateConfirmation(payment.getId());

        assertEquals(RtgsPaymentStatus.QUEUED, confirmed.getStatus());
        assertEquals(1, confirmed.getJournals().size());
        assertEquals("STAGE_1_AFTER_APPROVAL", confirmed.getJournals().getFirst().getStage());
    }

    @Test
    void settlementCompletesPaymentAndPostsSecondStageJournal() {
        RtgsPayment payment = createPayment("TX-2");

        service.submitPayment(payment.getId(), "maker-a");
        service.approvePayment(payment.getId(), "checker-a");
        service.simulateSubmit(payment.getId());
        service.simulateConfirmation(payment.getId());
        RtgsPayment settled = service.simulateSettlement(payment.getId());

        assertEquals(RtgsPaymentStatus.COMPLETED, settled.getStatus());
        assertEquals(2, settled.getJournals().size());
        assertEquals("STAGE_2_SETTLEMENT_FINALITY", settled.getJournals().get(1).getStage());
    }

    @Test
    void duplicateTransactionIdIsRejectedLocally() {
        createPayment("TX-3");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> createPayment("TX-3"));

        assertEquals("Duplicate RTGS transactionId is not allowed in the local PoC idempotency index.", exception.getMessage());
    }

    @Test
    void sameMakerAndCheckerIsRejected() {
        RtgsPayment payment = createPayment("TX-4");

        service.submitPayment(payment.getId(), "maker-a");

        assertThrows(IllegalArgumentException.class, () -> service.approvePayment(payment.getId(), "maker-a"));
    }

    @Test
    void unmatchedInboundItemCreatesR3Break() {
        RtgsInboundRequest request = new RtgsInboundRequest();
        request.setExternalReference("IN-1");
        request.setBeneficiaryAccount("UNKNOWN");
        request.setAmount(new BigDecimal("5000"));

        service.simulateInbound(request);
        R3ReconciliationRun run = service.runR3(LocalDate.of(2026, 8, 31));

        assertEquals("2026-08-31", run.getBusinessDate());
        assertEquals(1, service.getR3Breaks().size());
        assertEquals(R3ReconciliationResult.BREAK_MISSING_INTERNAL, service.getR3Breaks().getFirst().getResult());
    }

    private RtgsPayment createPayment(String transactionId) {
        RtgsPaymentRequest request = new RtgsPaymentRequest();
        request.setTransactionId(transactionId);
        request.setSourceAccountId(100L);
        request.setCreditorName("Beneficiary");
        request.setCreditorAccount("KM123");
        request.setCreditorBic("BICCKMKM");
        request.setAmount(new BigDecimal("10000"));
        request.setExternalMode(AtsSimulationMode.API_PROPOSAL);
        request.setMaker("maker-a");
        return service.createPayment(request);
    }
}
