<?php

return [
    /*
    |--------------------------------------------------------------------------
    | Antrean inspeksi tanpa jadwal
    |--------------------------------------------------------------------------
    |
    | Inspeksi lapangan tidak boleh bergantung pada ada/tidaknya jadwal patroli.
    | Ketika sebuah laporan butuh pengukuran tetapi tidak ada shift patroli yang
    | cocok, sistem membuat **kunjungan hari itu** secara otomatis lalu
    | mengantrekannya (lihat App\Services\AdHocVisitPlanner).
    |
    | Matikan `auto_queue` bila ingin kembali ke perilaku lama (laporan hanya
    | ditandai `[PERLU INSPEKSI]` dan menunggu supervisor).
    |
    */
    'auto_queue' => env('INSPECTION_AUTO_QUEUE', true),

    /*
    | Batas pekerjaan otomatis per tim per hari. Bila terlampaui, laporan tetap
    | ditandai `[PERLU INSPEKSI]` agar supervisor memutuskan sendiri — jauh lebih
    | baik daripada mengirim petugas ke belasan lokasi tanpa rencana.
    */
    'auto_visit_max_per_day' => (int) env('INSPECTION_AUTO_VISIT_MAX_PER_DAY', 6),

    /*
    | Jam default kunjungan otomatis (dipakai reminder pagi/sore).
    */
    'default_jam_mulai' => env('INSPECTION_DEFAULT_JAM_MULAI', '08:00'),
    'default_jam_selesai' => env('INSPECTION_DEFAULT_JAM_SELESAI', '16:00'),
];
