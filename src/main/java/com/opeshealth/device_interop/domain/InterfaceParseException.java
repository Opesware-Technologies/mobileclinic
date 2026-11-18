package com.opeshealth.device_interop.domain;

/** A device/analyser message that does not conform to the standard it claims; the text names the segment/record, never the patient data. */
public class InterfaceParseException extends RuntimeException {
    public InterfaceParseException(String message) { super(message); }
}
