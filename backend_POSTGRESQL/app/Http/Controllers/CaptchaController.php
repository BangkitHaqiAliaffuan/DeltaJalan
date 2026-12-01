<?php

namespace App\Http\Controllers;

use App\Services\SimpleCaptchaService;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class CaptchaController extends Controller
{
    public function __construct(
        private readonly SimpleCaptchaService $captcha,
    ) {}

    /**
     * GET /api/captcha/challenge?purpose=warga_report|inspection_submit
     *
     * Publik agar form /lapor tanpa login bisa meminta soal, tetapi bila request
     * membawa token Sanctum yang sah maka challenge diikat ke user_id tersebut.
     */
    public function challenge(Request $request): JsonResponse
    {
        $purpose = trim((string) $request->query('purpose', SimpleCaptchaService::PURPOSE_WARGA_REPORT));
        $user = $request->user('sanctum');

        $challenge = $this->captcha->issue(
            purpose: $purpose,
            ownerId: $user ? (int) $user->id : null,
        );

        return response()->json([
            'success' => true,
            'data' => $challenge,
        ]);
    }
}
