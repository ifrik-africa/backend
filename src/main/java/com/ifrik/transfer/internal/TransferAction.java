package com.ifrik.transfer.internal;

/** Actions qui font changer un transfert de statut. */
enum TransferAction {
    SUBMIT_PROOF,
    CONFIRM_DEPOSIT,
    REJECT_DEPOSIT,
    START_PROCESSING,
    MARK_PAID,
    AGENCY_CASH_IN,
    AGENCY_CASH_OUT,
    WALLET_PAY,
    CANCEL,
    REJECT
}
