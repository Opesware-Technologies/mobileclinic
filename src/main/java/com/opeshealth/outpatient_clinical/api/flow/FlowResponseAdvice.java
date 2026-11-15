package com.opeshealth.outpatient_clinical.api.flow;

import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** Maps the responses of the three G1 flow controllers (and only those) to lowercase enum values and ISO instants. */
@RestControllerAdvice(assignableTypes = {SchedulingController.class, PatientQueueController.class, ReferralsController.class})
public class FlowResponseAdvice implements ResponseBodyAdvice<Object> {
    @Override public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) { return true; }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter rt, MediaType mt, Class<? extends HttpMessageConverter<?>> ct, ServerHttpRequest req, ServerHttpResponse res) { return FlowViews.of(body); }
}
