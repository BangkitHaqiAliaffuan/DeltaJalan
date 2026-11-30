<?php

namespace App\Mail;

use Illuminate\Bus\Queueable;
use Illuminate\Mail\Mailable;
use Illuminate\Mail\Mailables\Content;
use Illuminate\Mail\Mailables\Envelope;
use Illuminate\Queue\SerializesModels;

/**
 * Email berisi kode reset kata sandi warga.
 *
 * SENGAJA TIDAK ShouldQueue, alasannya sama dengan OtpVerificationMail: jalur
 * ini kritis (pengguna menunggu di layar), dan dengan QUEUE_CONNECTION=database
 * tanpa `queue:work` email ber-queue tidak akan pernah terkirim.
 */
class ResetPasswordMail extends Mailable
{
    use Queueable, SerializesModels;

    public function __construct(
        public readonly string $code,
        public readonly string $recipientName,
        public readonly int $ttlMinutes,
    ) {}

    public function envelope(): Envelope
    {
        return new Envelope(
            subject: 'Kode Reset Kata Sandi DeltaJalan',
        );
    }

    public function content(): Content
    {
        return new Content(
            view: 'emails.password-reset',
            with: [
                'code' => $this->code,
                'recipientName' => $this->recipientName,
                'ttlMinutes' => $this->ttlMinutes,
            ],
        );
    }
}
