package com.danielealbano.androidremotecontrolmcp.privacy

/** Categories tools still name when they batch fields. The pass-through gate does not redact them. */
enum class PiiCategory {
    CREDENTIALS,
    CARDS_AND_IBAN,
    EMAILS,
    PHONE_NUMBERS,
    NAMES,
    ADDRESSES,
    NATIONAL_IDS,
}
