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

import com.axian.fineract.payment.rtgs.data.R3ReconciliationItem;
import com.axian.fineract.payment.rtgs.data.R3ReconciliationRun;
import com.axian.fineract.payment.rtgs.data.RtgsInboundItem;
import com.axian.fineract.payment.rtgs.data.RtgsInboundRequest;
import com.axian.fineract.payment.rtgs.data.RtgsPayment;
import com.axian.fineract.payment.rtgs.data.RtgsPaymentRequest;
import java.time.LocalDate;
import java.util.List;

public interface AxianRtgsService {

    RtgsPayment createPayment(RtgsPaymentRequest request);

    List<RtgsPayment> getPayments();

    RtgsPayment getPayment(Long id);

    RtgsPayment submitPayment(Long id, String actor);

    RtgsPayment approvePayment(Long id, String actor);

    RtgsPayment rejectPayment(Long id, String actor, String reason);

    RtgsPayment simulateSubmit(Long id);

    RtgsPayment simulateConfirmation(Long id);

    RtgsPayment simulateSettlement(Long id);

    RtgsPayment simulateRejection(Long id, String reason);

    RtgsPayment simulateTimeout(Long id);

    RtgsInboundItem simulateInbound(RtgsInboundRequest request);

    RtgsInboundItem matchInbound(Long id, Long matchedAccountId, String actor);

    R3ReconciliationRun runR3(LocalDate businessDate);

    List<R3ReconciliationItem> getR3Breaks();
}
