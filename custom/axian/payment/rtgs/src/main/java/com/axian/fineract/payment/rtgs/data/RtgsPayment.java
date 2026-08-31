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
package com.axian.fineract.payment.rtgs.data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class RtgsPayment {

    private Long id;
    private String transactionId;
    private Long sourceAccountId;
    private String debtorBic;
    private String creditorName;
    private String creditorAccount;
    private String creditorBic;
    private String creditorBank;
    private BigDecimal amount;
    private String currency;
    private String chargeBearer;
    private String remittanceInformation;
    private String messageUserReference;
    private String priority;
    private Boolean possibleDuplicate;
    private RtgsPaymentStatus status;
    private String maker;
    private String checker;
    private AtsSimulationMode externalMode;
    private String externalReference;
    private String confirmationStatus;
    private String rejectionReason;
    private String createdAt;
    private String updatedAt;
    @Builder.Default
    private List<RtgsJournalLink> journals = new ArrayList<>();
    @Builder.Default
    private List<RtgsPaymentAuditEntry> audit = new ArrayList<>();
    private AtsSimulationTrace atsTrace;
}
