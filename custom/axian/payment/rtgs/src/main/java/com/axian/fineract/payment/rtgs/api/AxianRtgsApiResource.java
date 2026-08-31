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
package com.axian.fineract.payment.rtgs.api;

import com.axian.fineract.payment.rtgs.data.RtgsActionRequest;
import com.axian.fineract.payment.rtgs.data.RtgsInboundRequest;
import com.axian.fineract.payment.rtgs.data.RtgsPaymentRequest;
import com.axian.fineract.payment.rtgs.service.AxianRtgsService;
import com.google.gson.Gson;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.apache.fineract.infrastructure.security.service.PlatformSecurityContext;
import org.springframework.stereotype.Component;

@Component
@Path("/v1/rtgs")
@RequiredArgsConstructor
public class AxianRtgsApiResource {

    private final PlatformSecurityContext context;
    private final AxianRtgsService rtgsService;
    private final Gson gson = new Gson();

    @POST
    @Path("payments")
    @Consumes({ MediaType.APPLICATION_JSON })
    @Produces({ MediaType.APPLICATION_JSON })
    public String createPayment(final String apiRequestBodyAsJson) {
        context.authenticatedUser();
        return gson.toJson(rtgsService.createPayment(gson.fromJson(apiRequestBodyAsJson, RtgsPaymentRequest.class)));
    }

    @GET
    @Path("payments")
    @Produces({ MediaType.APPLICATION_JSON })
    public String getPayments() {
        context.authenticatedUser();
        return gson.toJson(rtgsService.getPayments());
    }

    @GET
    @Path("payments/{id}")
    @Produces({ MediaType.APPLICATION_JSON })
    public String getPayment(@PathParam("id") final Long id) {
        context.authenticatedUser();
        return gson.toJson(rtgsService.getPayment(id));
    }

    @POST
    @Path("payments/{id}/submit")
    @Consumes({ MediaType.APPLICATION_JSON })
    @Produces({ MediaType.APPLICATION_JSON })
    public String submitPayment(@PathParam("id") final Long id, final String apiRequestBodyAsJson) {
        context.authenticatedUser();
        RtgsActionRequest request = actionRequest(apiRequestBodyAsJson);
        return gson.toJson(rtgsService.submitPayment(id, request.getActor()));
    }

    @POST
    @Path("payments/{id}/approve")
    @Consumes({ MediaType.APPLICATION_JSON })
    @Produces({ MediaType.APPLICATION_JSON })
    public String approvePayment(@PathParam("id") final Long id, final String apiRequestBodyAsJson) {
        context.authenticatedUser();
        RtgsActionRequest request = actionRequest(apiRequestBodyAsJson);
        return gson.toJson(rtgsService.approvePayment(id, request.getActor()));
    }

    @POST
    @Path("payments/{id}/reject")
    @Consumes({ MediaType.APPLICATION_JSON })
    @Produces({ MediaType.APPLICATION_JSON })
    public String rejectPayment(@PathParam("id") final Long id, final String apiRequestBodyAsJson) {
        context.authenticatedUser();
        RtgsActionRequest request = actionRequest(apiRequestBodyAsJson);
        return gson.toJson(rtgsService.rejectPayment(id, request.getActor(), request.getReason()));
    }

    @POST
    @Path("payments/{id}/simulate-submit")
    @Produces({ MediaType.APPLICATION_JSON })
    public String simulateSubmit(@PathParam("id") final Long id) {
        context.authenticatedUser();
        return gson.toJson(rtgsService.simulateSubmit(id));
    }

    @POST
    @Path("payments/{id}/simulate-confirmation")
    @Produces({ MediaType.APPLICATION_JSON })
    public String simulateConfirmation(@PathParam("id") final Long id) {
        context.authenticatedUser();
        return gson.toJson(rtgsService.simulateConfirmation(id));
    }

    @POST
    @Path("payments/{id}/simulate-settlement")
    @Produces({ MediaType.APPLICATION_JSON })
    public String simulateSettlement(@PathParam("id") final Long id) {
        context.authenticatedUser();
        return gson.toJson(rtgsService.simulateSettlement(id));
    }

    @POST
    @Path("payments/{id}/simulate-rejection")
    @Consumes({ MediaType.APPLICATION_JSON })
    @Produces({ MediaType.APPLICATION_JSON })
    public String simulateRejection(@PathParam("id") final Long id, final String apiRequestBodyAsJson) {
        context.authenticatedUser();
        RtgsActionRequest request = actionRequest(apiRequestBodyAsJson);
        return gson.toJson(rtgsService.simulateRejection(id, request.getReason()));
    }

    @POST
    @Path("payments/{id}/simulate-timeout")
    @Produces({ MediaType.APPLICATION_JSON })
    public String simulateTimeout(@PathParam("id") final Long id) {
        context.authenticatedUser();
        return gson.toJson(rtgsService.simulateTimeout(id));
    }

    @POST
    @Path("inbound/simulate")
    @Consumes({ MediaType.APPLICATION_JSON })
    @Produces({ MediaType.APPLICATION_JSON })
    public String simulateInbound(final String apiRequestBodyAsJson) {
        context.authenticatedUser();
        return gson.toJson(rtgsService.simulateInbound(gson.fromJson(apiRequestBodyAsJson, RtgsInboundRequest.class)));
    }

    @POST
    @Path("inbound/{id}/match")
    @Consumes({ MediaType.APPLICATION_JSON })
    @Produces({ MediaType.APPLICATION_JSON })
    public String matchInbound(@PathParam("id") final Long id, final String apiRequestBodyAsJson) {
        context.authenticatedUser();
        RtgsActionRequest request = actionRequest(apiRequestBodyAsJson);
        return gson.toJson(rtgsService.matchInbound(id, request.getMatchedAccountId(), request.getActor()));
    }

    @POST
    @Path("reconciliation/r3/run")
    @Consumes({ MediaType.APPLICATION_JSON })
    @Produces({ MediaType.APPLICATION_JSON })
    public String runR3(final String apiRequestBodyAsJson) {
        context.authenticatedUser();
        RtgsActionRequest request = actionRequest(apiRequestBodyAsJson);
        LocalDate businessDate = request.getBusinessDate() == null ? null : LocalDate.parse(request.getBusinessDate());
        return gson.toJson(rtgsService.runR3(businessDate));
    }

    @GET
    @Path("reconciliation/r3/breaks")
    @Produces({ MediaType.APPLICATION_JSON })
    public String getR3Breaks() {
        context.authenticatedUser();
        return gson.toJson(rtgsService.getR3Breaks());
    }

    private RtgsActionRequest actionRequest(String json) {
        if (json == null || json.isBlank()) {
            return new RtgsActionRequest();
        }
        return gson.fromJson(json, RtgsActionRequest.class);
    }
}
