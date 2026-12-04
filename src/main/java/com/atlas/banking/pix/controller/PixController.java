package com.atlas.banking.pix.controller;

import com.atlas.banking.pix.dto.*;
import com.atlas.banking.pix.service.PixService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/pix")
public class PixController {

    private final PixService pixService;

    public PixController(PixService pixService) {
        this.pixService = pixService;
    }

    @PostMapping("/keys")
    public ResponseEntity<PixKeyResponse> createKey(
            Authentication authentication,
            @Valid @RequestBody PixKeyRequest request
    ) {
        return ResponseEntity.status(201)
                .body(pixService.createKey(authentication.getName(), request));
    }

    @GetMapping("/keys")
    public List<PixKeyResponse> listKeys(Authentication authentication) {
        return pixService.listKeys(authentication.getName());
    }

    @DeleteMapping("/keys/{id}")
    public ResponseEntity<Void> deactivateKey(
            Authentication authentication,
            @PathVariable UUID id
    ) {
        pixService.deactivateKey(authentication.getName(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/charges")
    public ResponseEntity<PixChargeResponse> createCharge(
            Authentication authentication,
            @Valid @RequestBody PixChargeRequest request
    ) {
        return ResponseEntity.status(201)
                .body(pixService.createCharge(authentication.getName(), request));
    }

    @GetMapping("/charges/{id}")
    public PixChargeResponse getCharge(
            Authentication authentication,
            @PathVariable UUID id
    ) {
        return pixService.getCharge(authentication.getName(), id);
    }

    @GetMapping(value = "/charges/{id}/qrcode", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> getChargeQrCode(
            Authentication authentication,
            @PathVariable UUID id
    ) {
        byte[] image = pixService.generateChargeQrCode(authentication.getName(), id);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"atlas-pix-" + id + ".png\"")
                .body(image);
    }

    @PostMapping("/payments")
    public PixTransferResponse payCharge(
            Authentication authentication,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestParam(required = false) String sourceAccountNumber,
            @RequestBody @Valid PixPaymentRequest request
    ) {
        return pixService.payCharge(
                authentication.getName(), request.payload(), idempotencyKey, sourceAccountNumber
        );
    }

    @PostMapping("/transfers")
    public PixTransferResponse transfer(
            Authentication authentication,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody PixTransferRequest request
    ) {
        return pixService.transferByKey(authentication.getName(), request, idempotencyKey);
    }

    @GetMapping("/transfers")
    public List<PixTransferResponse> listTransfers(Authentication authentication) {
        return pixService.listTransfers(authentication.getName());
    }
}
