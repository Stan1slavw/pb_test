package com.stanislav.pb_test.wallet.entity;

public enum EntryKind {
    /** Balance the wallet had before the ledger was introduced (written by migration). */
    OPENING,
    /** Balance change caused by a posted payment. */
    PAYMENT
}
