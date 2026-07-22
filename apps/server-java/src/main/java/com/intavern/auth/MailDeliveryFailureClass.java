package com.intavern.auth;

/** Stable retry-safety classification for an Account mail delivery failure. */
public enum MailDeliveryFailureClass {
  TRANSIENT,
  PERMANENT,
  INDETERMINATE
}
