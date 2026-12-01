<?php

namespace Tests;

use Illuminate\Foundation\Testing\TestCase as BaseTestCase;
use Illuminate\Support\Facades\Http;

abstract class TestCase extends BaseTestCase
{
    protected function setUp(): void
    {
        parent::setUp();

        // Suite tidak boleh menghubungi api.pwnedpasswords.com: beri jawaban
        // default "tidak ditemukan". PasswordPolicyTest menimpa stub ini untuk
        // menguji deteksi kebocoran maupun jalur gagal-terbuka.
        Http::fake([
            'api.pwnedpasswords.com/*' => Http::response('', 200),
        ]);
    }
}
