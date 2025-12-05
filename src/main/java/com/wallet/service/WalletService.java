package com.wallet.service;

import com.wallet.dto.WalletOperationRequest;
import com.wallet.dto.WalletResponse;
import com.wallet.entity.OperationType;
import com.wallet.entity.Wallet;
import com.wallet.exception.InsufficientFundsException;
import com.wallet.exception.WalletNotFoundException;
import com.wallet.repository.WalletRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class WalletService {

    private final WalletRepository walletRepository;

    @Transactional
    @Retryable(maxAttempts = 3, retryFor = {OptimisticLockingFailureException.class})
    public WalletResponse processOperation(WalletOperationRequest request) {
        UUID walletId = request.getWalletId();

        // Используем пессимистическую блокировку для конкурентного доступа
        Wallet wallet = walletRepository.findByIdForUpdate(walletId)
                .orElseGet(() -> {
                    log.info("Creating new wallet with ID: {}", walletId);
                    Wallet newWallet = new Wallet();
                    newWallet.setId(walletId);
                    newWallet.setBalance(BigDecimal.ZERO);
                    return walletRepository.save(newWallet);
                });

        BigDecimal newBalance;
        BigDecimal amount = request.getAmount();

        if (request.getOperationType() == OperationType.DEPOSIT) {
            newBalance = wallet.getBalance().add(amount);
            log.info("Depositing {} to wallet {}. Old balance: {}, New balance: {}",
                    amount, walletId, wallet.getBalance(), newBalance);
        } else { // WITHDRAW
            if (wallet.getBalance().compareTo(amount) < 0) {
                throw new InsufficientFundsException(
                        String.format("Insufficient funds. Available: %s, Requested: %s",
                                wallet.getBalance(), amount)
                );
            }
            newBalance = wallet.getBalance().subtract(amount);
            log.info("Withdrawing {} from wallet {}. Old balance: {}, New balance: {}",
                    amount, walletId, wallet.getBalance(), newBalance);
        }

        wallet.setBalance(newBalance);
        Wallet savedWallet = walletRepository.save(wallet);

        return mapToResponse(savedWallet);
    }

    public WalletResponse getWallet(UUID walletId) {
        Wallet wallet = walletRepository.findById(walletId)
                .orElseThrow(() -> new WalletNotFoundException(
                        String.format("Wallet not found: %s", walletId)
                ));
        return mapToResponse(wallet);
    }

    private WalletResponse mapToResponse(Wallet wallet) {
        return new WalletResponse(
                wallet.getId(),
                wallet.getBalance(),
                wallet.getCreatedAt(),
                wallet.getUpdatedAt()
        );
    }
}