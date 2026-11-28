package com.puneetjeswani.razorpay.operations_service.settlement;

import com.puneetjeswani.razorpay.common_lib.entity.Money;
import com.puneetjeswani.razorpay.operations_service.settlement.dto.BankTransferResult;

import java.util.UUID;

public interface BankTransferProcessor {

    BankTransferResult initiate(UUID settlementId, UUID merchantId, Money amount,
                                String bankAccount, String ifsc);
}
