import { createFileRoute, Link, redirect } from "@tanstack/react-router";
import { isLoggedIn, getCurrentUser } from "@/lib/auth";
import { useState, useRef, useEffect, useCallback, useMemo } from "react";
import { PublicLayout } from "@/components/jk/PublicLayout";
import { Icon } from "@/components/jk/Icon";
import { API_BASE_URL } from "@/lib/aiStore";
import exifr from "exifr";
import {
  reverseGeocode,
  isNativePlatform,
  nativeTakePhoto,
  convertFileSrc,
  getBrowserLocation,
} from "@/hooks/useLocationFromPhoto";
import { compressImage } from "@/lib/compressImage";
import { FraudWarningModal } from "@/components/jk/FraudWarningModal";
import { ActionSheet } from "@/components/jk/ActionSheet";
import { validatePhotoDate } from "@/lib/validatePhotoDate";
import type { PhotoDateValidationStatus } from "@/lib/validatePhotoDate";
import { readExifOnce } from "@/lib/exifCache";
import { analyzeImageQuality } from "@/lib/imageQualityCheck";
import { computeFileHash } from "@/lib/hash";
import { PhotoExifGps } from "@jalankita/capacitor-exif-gps";
import { validateIndonesianPhone, validateNamaLengkap } from "@/lib/validators";
import { SimpleCaptchaField } from "@/components/jk/SimpleCaptchaField";
import { CAPTCHA_PURPOSE_WARGA, isCaptchaError } from "@/lib/captcha";
import { useDuplicateCheck } from "@/hooks/useDuplicateCheck";
import { DuplicateChecker } from "@/components/jk/DuplicateChecker";
import { isInSidoarjoBbox } from "@/lib/sidoarjoBounds";

export const Route = createFileRoute("/lapor")({
  component: PublicLaporPage,
  beforeLoad: () => {
    if (isLoggedIn()) {
      const user = getCurrentUser();
      if (user?.role === "warga") {
        throw redirect({ to: "/warga/lapor" });
      }
      throw redirect({ to: "/" });
    }
  },
  head: () => ({ meta: [{ title: "Lapor Kerusakan — DeltaJalan" }] }),
});

const DISTRICT_OPTIONS = [
  "Sidoarjo",
  "Buduran",
  "Gedangan",
  "Sedati",
  "Waru",
  "Taman",
  "Krian",
  "Balongbendo",
  "Wonoayu",
  "Sukodono",
  "Candi",
  "Porong",
  "Krembung",
  "Tulangan",
  "Tanggulangin",
  "Jabon",
  "Tarik",
  "Prambon",
];

function getDeviceId(): string {
  const key = "jalankita_device_id";
  let id = localStorage.getItem(key);
  if (!id) {
    id = crypto.randomUUID();
    localStorage.setItem(key, id);
  }
  return id;
}

function getMobileCameraProps() {
  const ua = navigator.userAgent;
  const isMobile = /Mobi|Android|iPhone|iPad|iPod/i.test(ua);
  return isMobile ? { capture: "environment" as const } : {};
}

async function readPhotoCoords(file: File): Promise<{ lat: number | null; lng: number | null } | null> {
  try {
    const gps = await exifr.gps(file);
    if (gps?.latitude != null && gps?.longitude != null) {
      return { lat: gps.latitude, lng: gps.longitude };
    }
  } catch {
    /* empty */
  }
  return null;
}

function PublicLaporPage() {
  const fileInputRef = useRef<HTMLInputElement>(null);
  const geoPositionRef = useRef<{ lat: number; lng: number } | null>(null);
  const [reporterName, setReporterName] = useState("");
  const [phone, setPhone] = useState("");
  const [roadName, setRoadName] = useState("");
  const [district, setDistrict] = useState("");
  const [description, setDescription] = useState("");
  const [panjang, setPanjang] = useState("");
  const [lebar, setLebar] = useState("");
  const [latitude, setLatitude] = useState("");
  const [longitude, setLongitude] = useState("");
  const [photos, setPhotos] = useState<File[]>([]);
  const [photoPreviews, setPhotoPreviews] = useState<string[]>([]);
  const [qualityScoresArray, setQualityScoresArray] = useState<(string | null)[]>([]);
  const [photoHashes, setPhotoHashes] = useState<string[]>([]);
  const [photoCoords, setPhotoCoords] = useState<
    ({ lat: number | null; lng: number | null } | null)[]
  >([]);
  const [loading, setLoading] = useState(false);
  const [locating, setLocating] = useState(false);
  const [processing, setProcessing] = useState(false);
  const [showAddPhotoChoice, setShowAddPhotoChoice] = useState(false);
  const [locatingMessage, setLocatingMessage] = useState("");
  const [locationSource, setLocationSource] = useState<"exif" | "geolocation" | null>(null);
  const [geoError, setGeoError] = useState("");
  const [fullAddress, setFullAddress] = useState("");
  const [cameraModel, setCameraModel] = useState("");
  const [fraudModal, setFraudModal] = useState<{
    isOpen: boolean;
    status: PhotoDateValidationStatus;
    title: string;
    message: string;
  }>({ isOpen: false, status: "no_exif_date", title: "", message: "" });
  const [uploadWarnings, setUploadWarnings] = useState<string[]>([]);
  const [error, setError] = useState("");
  const [reporterNameError, setReporterNameError] = useState("");
  const [phoneError, setPhoneError] = useState("");
  const [success, setSuccess] = useState<{ reportCode: string; warnings?: string[] } | null>(null);
  const [serverRemaining, setServerRemaining] = useState<number | null>(null);
  const [confirmed, setConfirmed] = useState(false);
  const [initialized, setInitialized] = useState(false);

  const duplicateCheck = useDuplicateCheck(
    latitude ? parseFloat(latitude) : null,
    longitude ? parseFloat(longitude) : null,
    district,
    roadName,
    locationSource !== null && !locating,
    photoHashes,
    photoCoords,
  );

  const fetchRemaining = useCallback(async () => {
    try {
      const res = await fetch(`${API_BASE_URL}/v1/reports/remaining`, {
        headers: { "X-Device-ID": getDeviceId() },
      });
      const json = await res.json();
      if (json.success && json.data) {
        setServerRemaining(json.data.remaining);
      }
    } catch {
      // fallback to localStorage
      setServerRemaining(null);
    } finally {
      setInitialized(true);
    }
  }, []);

  useEffect(() => {
    fetchRemaining();
  }, [fetchRemaining]);

  useEffect(() => {
    if (!success || confirmed) return;
    const handler = (e: BeforeUnloadEvent) => {
      e.preventDefault();
      e.returnValue = "";
    };
    window.addEventListener("beforeunload", handler);
    return () => window.removeEventListener("beforeunload", handler);
  }, [success, confirmed]);

  // ── Simple Captcha (pengganti reCAPTCHA v3) ──────────────────────────
  // Token challenge bersifat sekali pakai: setiap submit butuh soal baru,
  // jadi `captchaReset` dinaikkan ketika server menolak captcha.
  const [captcha, setCaptcha] = useState({ token: "", answer: "" });
  const [captchaReset, setCaptchaReset] = useState(0);

  const cameraProps = getMobileCameraProps();
  const isCameraMode = "capture" in cameraProps;
  const isNative = isNativePlatform();
  const isAndroidWeb = /Android/i.test(navigator.userAgent) && !isNative;
  const isBlocked = serverRemaining !== null && serverRemaining <= 0;
  const isEvidenceMode = duplicateCheck.evidenceTarget != null;

  const dupBlocked = (() => {
    const main = duplicateCheck.photoResults.find((r) => r.index === 0);
    if (main) {
      return (
        main.class === "spatial_dup" &&
        main.report != null &&
        main.report.status !== "Menunggu Review" &&
        main.report.status !== "Ditolak" &&
        main.distance != null &&
        main.distance <= 6
      );
    }
    return (
      duplicateCheck.activeReport != null &&
      duplicateCheck.activeReport.status !== "Menunggu Review" &&
      duplicateCheck.activeReport.status !== "Ditolak" &&
      duplicateCheck.nearestDistance != null &&
      duplicateCheck.nearestDistance <= 6
    );
  })();

  const canSubmit =
    (isEvidenceMode ? true : reporterName.trim().length > 0) &&
    (isEvidenceMode ? true : phone.trim().length > 0) &&
    (isEvidenceMode ? true : roadName.trim().length > 0) &&
    (isEvidenceMode ? true : district.length > 0) &&
    (isEvidenceMode ? true : latitude.length > 0) &&
    (isEvidenceMode ? true : longitude.length > 0) &&
    photos.length >= 1;

  const isEvidenceSending = duplicateCheck.addEvidenceState === "loading";

  const evidenceFiles = useMemo(() => {
    if (duplicateCheck.photoResults.length > 0) {
      return duplicateCheck.photoResults
        .filter(
          (r) =>
            r.class === "spatial_dup" &&
            r.report !== null &&
            r.report.status === "Menunggu Review",
        )
        .map((r) => photos[r.index])
        .filter((f): f is File => Boolean(f));
    }
    return photos[0] ? [photos[0]] : [];
  }, [duplicateCheck.photoResults, photos]);

  const skipIndexes = useMemo(() => {
    const set = new Set<number>();
    if (duplicateCheck.summary.duplicate_count === 0) return set;
    duplicateCheck.photoResults.forEach((r) => {
      if (r.class !== "valid") set.add(r.index);
    });
    return set;
  }, [duplicateCheck.photoResults, duplicateCheck.summary]);

  const pendingRemoveIdx = useRef<number[]>([]);

  function closeFraudModal() {
    if (fraudModal.status === "outside_sidoarjo" && pendingRemoveIdx.current.length > 0) {
      const idxSet = new Set(pendingRemoveIdx.current);
      setPhotos((prev) => prev.filter((_, i) => !idxSet.has(i)));
      setPhotoPreviews((prev) => prev.filter((_, i) => !idxSet.has(i)));
      setQualityScoresArray((prev) => prev.filter((_, i) => !idxSet.has(i)));
      setPhotoHashes((prev) => prev.filter((_, i) => !idxSet.has(i)));
      setPhotoCoords((prev) => prev.filter((_, i) => !idxSet.has(i)));
      if (idxSet.has(0)) setCameraModel("");
      pendingRemoveIdx.current = [];
    }
    setFraudModal((s) => ({ ...s, isOpen: false }));
  }

  function removePhoto(index: number) {
    setPhotos((prev) => prev.filter((_, i) => i !== index));
    setPhotoPreviews((prev) => prev.filter((_, i) => i !== index));
    setQualityScoresArray((prev) => prev.filter((_, i) => i !== index));
    setPhotoHashes((prev) => prev.filter((_, i) => i !== index));
    setPhotoCoords((prev) => prev.filter((_, i) => i !== index));
    if (index === 0) {
      setCameraModel("");
    }
  }

  function handleNameBlur() {
    if (!reporterName) {
      setReporterNameError("");
      return;
    }
    const result = validateNamaLengkap(reporterName);
    if (!result.valid) {
      setReporterNameError(result.error!);
    } else {
      setReporterNameError("");
      setReporterName(result.normalized);
    }
  }

  function handlePhoneBlur() {
    if (!phone) {
      setPhoneError("");
      return;
    }
    const result = validateIndonesianPhone(phone);
    if (!result.valid) {
      setPhoneError(result.error!);
    } else {
      setPhoneError("");
      setPhone(result.normalized);
    }
  }

  async function applyCoordinates(lat: number, lng: number, source: "exif" | "geolocation") {
    setLocatingMessage("Mengidentifikasi lokasi...");

    if (!isInSidoarjoBbox(lat, lng)) {
      setFraudModal({
        isOpen: true,
        status: "outside_sidoarjo",
        title: "Lokasi di Luar Kabupaten Sidoarjo",
        message:
          "Foto ini diambil di luar wilayah Kabupaten Sidoarjo. " +
          "Sistem hanya menerima laporan untuk kerusakan jalan di wilayah Kabupaten Sidoarjo. " +
          "Silakan ambil foto baru di lokasi yang berada dalam Kabupaten Sidoarjo.",
      });
      setLocating(false);
      return;
    }

    setLatitude(lat.toFixed(6));
    setLongitude(lng.toFixed(6));
    setLocationSource(source);

    const geo = await reverseGeocode(lat, lng);
    if (geo.namaJalan) setRoadName(geo.namaJalan);
    if (geo.kecamatan) setDistrict(geo.kecamatan);
    if (geo.fullAddress) setFullAddress(geo.fullAddress);

    setLocating(false);
  }

  async function processPhotoForGps(file: File) {
    setGeoError("");
    setLocating(true);
    setLocatingMessage("Membaca GPS dari foto...");

    const gps = await exifr.gps(file);
    if (gps?.latitude && gps?.longitude) {
      await applyCoordinates(gps.latitude, gps.longitude, "exif");
      return;
    }

    if (!isCameraMode) {
      const msg =
        "Foto yang diunggah tidak memiliki data GPS. Gunakan kamera untuk mengambil foto langsung, " +
        "atau aktifkan GPS perangkat sebelum memotret.";
      setGeoError(msg);
      setLocating(false);
      return;
    }

    if (navigator.geolocation) {
      setLocatingMessage("Mendeteksi lokasi perangkat...");
      navigator.geolocation.getCurrentPosition(
        (pos) => {
          geoPositionRef.current = { lat: pos.coords.latitude, lng: pos.coords.longitude };
          applyCoordinates(pos.coords.latitude, pos.coords.longitude, "geolocation");
        },
        () => {
          setGeoError("Gagal mendeteksi lokasi. Pastikan GPS aktif, atau isi manual.");
          setLocating(false);
        },
        { enableHighAccuracy: true, timeout: 15000, maximumAge: 60000 },
      );
      return;
    }

    setGeoError("Geolokasi tidak didukung browser ini. Isi koordinat manual.");
    setLocating(false);
  }

  async function handlePhotosChange(e: React.ChangeEvent<HTMLInputElement>) {
    const incoming = Array.from(e.target.files || []);
    if (incoming.length === 0) return;
    const remaining = 3 - photos.length;
    const toProcess = incoming.slice(0, remaining);

    setProcessing(true);
    setFraudModal((s) => ({ ...s, isOpen: false }));
    setUploadWarnings([]);

    try {
      const newPhotos: File[] = [];
      const newPreviews: string[] = [];
      const newQualityScores: (string | null)[] = [];
      const newHashes: string[] = [];
      const newCoords: ({ lat: number | null; lng: number | null } | null)[] = [];
      const warnings: string[] = [];

      if (incoming.length > remaining) {
        warnings.push(
          `Hanya ${remaining} foto yang bisa ditambahkan (maks 3 foto per laporan), ${incoming.length - remaining} foto diabaikan.`,
        );
      }
      let isFirstInBatch = true;

      for (const rawFile of toProcess) {
        const compressed = await compressImage(rawFile);

        const dateVal = await validatePhotoDate(compressed, 7);
        if (dateVal.status !== "valid") {
          if (photos.length === 0 && newPhotos.length === 0) {
            setFraudModal({
              isOpen: true,
              status: dateVal.status,
              title: dateVal.title,
              message: dateVal.message,
            });
            setProcessing(false);
            return;
          }
          warnings.push(`"${rawFile.name}": ${dateVal.message}`);
          isFirstInBatch = false;
          continue;
        }

        const qualityCheck = await analyzeImageQuality(compressed);
        if (qualityCheck.status !== "good" && !qualityCheck.isWarningOnly) {
          if (photos.length === 0 && newPhotos.length === 0) {
            setFraudModal({
              isOpen: true,
              status: qualityCheck.status,
              title: qualityCheck.title,
              message: qualityCheck.message,
            });
            setProcessing(false);
            return;
          }
          warnings.push(`"${rawFile.name}": ${qualityCheck.message}`);
          isFirstInBatch = false;
          continue;
        }

        const cleanQuality = JSON.stringify({
          ...qualityCheck,
          title: undefined,
          message: undefined,
          isWarningOnly: undefined,
        });

        if (photos.length === 0 && isFirstInBatch) {
          try {
            const tags = await exifr.parse(compressed, ["Make", "Model"]);
            if (tags) {
              const make = (tags.Make as string) ?? "";
              const model = (tags.Model as string) ?? "";
              if (make || model) setCameraModel([make, model].filter(Boolean).join(" "));
            }
          } catch {
            /* empty */
          }
        }

        const hash = await computeFileHash(compressed);
        if (photoHashes.includes(hash) || newHashes.includes(hash)) {
          warnings.push(`"${rawFile.name}": Foto duplikat, dilewati`);
          isFirstInBatch = false;
          continue;
        }

        newPhotos.push(compressed);
        newPreviews.push(URL.createObjectURL(compressed));
        newQualityScores.push(cleanQuality);
        newHashes.push(hash);
        newCoords.push(await readPhotoCoords(compressed));
        isFirstInBatch = false;
      }

      if (newPhotos.length === 0) {
        setUploadWarnings(warnings);
        setProcessing(false);
        return;
      }

      setPhotos((prev) => [...prev, ...newPhotos].slice(0, 3));
      setPhotoPreviews((prev) => [...prev, ...newPreviews].slice(0, 3));
      setQualityScoresArray((prev) => [...prev, ...newQualityScores].slice(0, 3));
      setPhotoHashes((prev) => [...prev, ...newHashes].slice(0, 3));
      setPhotoCoords((prev) => [...prev, ...newCoords].slice(0, 3));

      if (warnings.length > 0) setUploadWarnings(warnings);

      // GPS from first new photo
      if (newPhotos.length > 0) {
        const startIdx = photos.length;
        const addedCountBP = Math.min(newPhotos.length, 3 - startIdx);
        pendingRemoveIdx.current = Array.from({ length: addedCountBP }, (_, i) => startIdx + i);
        await processPhotoForGps(newPhotos[0]);
      }

      setProcessing(false);
    } catch (err) {
      console.error("handlePhotosChange error:", err);
      setError("Gagal memproses foto. Silakan coba lagi.");
      setProcessing(false);
    }

    if (fileInputRef.current) fileInputRef.current.value = "";
  }

  // ── Capacitor Native Photo Handlers ──

  async function handleNativeCamera() {
    if (processing) return;
    setProcessing(true);
    setCameraModel("");
    setFraudModal((s) => ({ ...s, isOpen: false }));
    setUploadWarnings([]);

    try {
      // Pre-fetch geolocation SELAGIH dalam user gesture (button tap)
      const geoPromise = getBrowserLocation({ timeout: 10000, enableHighAccuracy: true });

      const result = await nativeTakePhoto();
      if (!result) {
        setProcessing(false);
        return;
      }

      const exif = await readExifOnce(result.file);
      if (!exif.dateValid) {
        setFraudModal({
          isOpen: true,
          status: "too_old",
          title: "Foto Tidak Valid",
          message: exif.photoDate
            ? "Tanggal foto lebih dari 7 hari yang lalu atau di masa depan."
            : "Foto tidak memiliki metadata tanggal.",
        });
        setProcessing(false);
        return;
      }

      const compressed = await compressImage(result.file);

      const qualityCheck = await analyzeImageQuality(compressed);
      if (qualityCheck.status !== "good" && !qualityCheck.isWarningOnly) {
        setFraudModal({
          isOpen: true,
          status: qualityCheck.status,
          title: qualityCheck.title,
          message: qualityCheck.message,
        });
        setProcessing(false);
        return;
      }

      const cleanQuality = JSON.stringify({
        ...qualityCheck,
        title: undefined,
        message: undefined,
        isWarningOnly: undefined,
      });

      const hash = await computeFileHash(compressed);

      setPhotos([compressed]);
      setPhotoPreviews([URL.createObjectURL(compressed)]);
      setQualityScoresArray([cleanQuality]);
      setPhotoHashes([hash]);
      setPhotoCoords([
        exif.gps?.latitude != null && exif.gps?.longitude != null
          ? { lat: exif.gps.latitude, lng: exif.gps.longitude }
          : null,
      ]);

      pendingRemoveIdx.current = [0];
      if (result.lat != null && result.lng != null) {
        await applyCoordinates(result.lat, result.lng, "exif");
      } else if (exif.gps) {
        await applyCoordinates(exif.gps.latitude, exif.gps.longitude, "exif");
      } else {
        const geo = await geoPromise;
        if (geo?.latitude && geo?.longitude) {
          await applyCoordinates(geo.latitude, geo.longitude, "geolocation");
        } else {
          await processPhotoForGps(compressed);
        }
      }

      setProcessing(false);
    } catch (err) {
      console.error("handleNativeCamera error:", err);
      setError("Gagal memproses foto. Silakan coba lagi.");
      setProcessing(false);
    }
  }

  async function handleNativeCameraAppend() {
    if (processing) return;
    setProcessing(true);
    setCameraModel("");
    setFraudModal((s) => ({ ...s, isOpen: false }));
    setUploadWarnings([]);

    try {
      const geoPromise = getBrowserLocation({ timeout: 10000, enableHighAccuracy: true });

      const result = await nativeTakePhoto();
      if (!result) {
        setProcessing(false);
        return;
      }

      const exif = await readExifOnce(result.file);
      if (!exif.dateValid) {
        setFraudModal({
          isOpen: true,
          status: "too_old",
          title: "Foto Tidak Valid",
          message: exif.photoDate
            ? "Tanggal foto lebih dari 7 hari yang lalu atau di masa depan."
            : "Foto tidak memiliki metadata tanggal.",
        });
        setProcessing(false);
        return;
      }

      const compressed = await compressImage(result.file);

      const qualityCheck = await analyzeImageQuality(compressed);
      if (qualityCheck.status !== "good" && !qualityCheck.isWarningOnly) {
        setFraudModal({
          isOpen: true,
          status: qualityCheck.status,
          title: qualityCheck.title,
          message: qualityCheck.message,
        });
        setProcessing(false);
        return;
      }

      const cleanQuality = JSON.stringify({
        ...qualityCheck,
        title: undefined,
        message: undefined,
        isWarningOnly: undefined,
      });

      if (exif.make || exif.model) setCameraModel([exif.make, exif.model].filter(Boolean).join(" "));

      const hash = await computeFileHash(compressed);

      const seenHashes = new Set(photoHashes);
      if (seenHashes.has(hash)) {
        setUploadWarnings(["Foto duplikat, dilewati"]);
        setProcessing(false);
        return;
      }

      setPhotos((prev) => [...prev, compressed].slice(0, 3));
      setPhotoPreviews((prev) => [...prev, URL.createObjectURL(compressed)].slice(0, 3));
      setQualityScoresArray((prev) => [...prev, cleanQuality].slice(0, 3));
      setPhotoHashes((prev) => [...prev, hash].slice(0, 3));
      setPhotoCoords((prev) =>
        [
          ...prev,
          exif.gps?.latitude != null && exif.gps?.longitude != null
            ? { lat: exif.gps.latitude, lng: exif.gps.longitude }
            : null,
        ].slice(0, 3),
      );

      pendingRemoveIdx.current = [photos.length];
      if (result.lat != null && result.lng != null) {
        await applyCoordinates(result.lat, result.lng, "exif");
      } else if (exif.gps) {
        await applyCoordinates(exif.gps.latitude, exif.gps.longitude, "exif");
      } else {
        const geo = await geoPromise;
        if (geo?.latitude && geo?.longitude) {
          await applyCoordinates(geo.latitude, geo.longitude, "geolocation");
        } else {
          await processPhotoForGps(compressed);
        }
      }

      setProcessing(false);
    } catch (err) {
      console.error("handleNativeCameraAppend error:", err);
      setError("Gagal memproses foto. Silakan coba lagi.");
      setProcessing(false);
    }
  }

  async function handleNativeGallery() {
    if (processing) return;
    setProcessing(true);
    setFraudModal((s) => ({ ...s, isOpen: false }));
    setUploadWarnings([]);

    try {
      const geoPromise = getBrowserLocation({ timeout: 10000, enableHighAccuracy: true });

      const pickResult = await PhotoExifGps.pickPhotos({ limit: 3 });
      if (!pickResult.photos?.length) {
        setProcessing(false);
        return;
      }

      const warnings: string[] = [];

      const results = await Promise.all(
        pickResult.photos.map(async (pick) => {
          const capUrl = convertFileSrc(pick.uri);
          let blob: Blob;
          try {
            const resp = await fetch(capUrl);
            blob = await resp.blob();
          } catch {
            return { error: `"${pick.name}": Gagal membaca foto` } as const;
          }
          const file = new File([blob], pick.name || "gallery.jpg", {
            type: blob.type || "image/jpeg",
          });

          const exif = await readExifOnce(file);
          if (!exif.dateValid) {
            return {
              error: `"${pick.name}": ${exif.photoDate ? "Tanggal foto lebih dari 7 hari" : "Tidak ada tanggal EXIF"}`,
              exif,
            } as const;
          }

          const compressed = await compressImage(file);
          const qualityCheck = await analyzeImageQuality(compressed);
          if (qualityCheck.status !== "good" && !qualityCheck.isWarningOnly) {
            return { error: `"${pick.name}": ${qualityCheck.message}`, exif } as const;
          }

          const cleanQuality = JSON.stringify({
            ...qualityCheck,
            title: undefined,
            message: undefined,
            isWarningOnly: undefined,
          });

          const hash = await computeFileHash(compressed);
          return {
            file: compressed,
            preview: URL.createObjectURL(compressed),
            quality: cleanQuality,
            hash,
            exif,
            pick,
          } as const;
        }),
      );

      let firstExif: Awaited<ReturnType<typeof readExifOnce>> | null = null;
      const newPhotos: File[] = [];
      const newPreviews: string[] = [];
      const newQualityScores: (string | null)[] = [];
      const newHashes: string[] = [];
      const newCoords: ({ lat: number | null; lng: number | null } | null)[] = [];
      const seenHashes = new Set(photoHashes);

      for (const r of results) {
        if ("error" in r) {
          if (newPhotos.length === 0 && r.exif) firstExif ??= r.exif;
          warnings.push(r.error);
          continue;
        }
        if (seenHashes.has(r.hash)) {
          warnings.push(`"${r.pick.name}": Foto duplikat, dilewati`);
          continue;
        }
        seenHashes.add(r.hash);
        firstExif ??= r.exif;
        newPhotos.push(r.file);
        newPreviews.push(r.preview);
        newQualityScores.push(r.quality);
        newHashes.push(r.hash);
        newCoords.push(
          r.exif?.gps?.latitude != null && r.exif?.gps?.longitude != null
            ? { lat: r.exif.gps.latitude, lng: r.exif.gps.longitude }
            : null,
        );
      }

      if (newPhotos.length === 0) {
        if (results.length > 0 && "error" in results[0]) {
          setFraudModal({
            isOpen: true,
            status: "too_old",
            title: "Foto Tidak Valid",
            message: warnings[0] ?? "Foto tidak memenuhi syarat.",
          });
        }
        setUploadWarnings(warnings);
        setProcessing(false);
        return;
      }

      if (firstExif?.make || firstExif?.model) {
        setCameraModel([firstExif.make, firstExif.model].filter(Boolean).join(" "));
      }

      setPhotos((prev) => [...prev, ...newPhotos].slice(0, 3));
      setPhotoPreviews((prev) => [...prev, ...newPreviews].slice(0, 3));
      setQualityScoresArray((prev) => [...prev, ...newQualityScores].slice(0, 3));
      setPhotoHashes((prev) => [...prev, ...newHashes].slice(0, 3));
      setPhotoCoords((prev) => [...prev, ...newCoords].slice(0, 3));
      if (warnings.length > 0) setUploadWarnings(warnings);

      // GPS from first photo
      const firstPick = pickResult.photos[0];
      const addedCount = Math.min(newPhotos.length, 3 - photos.length);
      pendingRemoveIdx.current = Array.from({ length: addedCount }, (_, i) => photos.length + i);
      if (firstPick.lat != null && firstPick.lng != null) {
        await applyCoordinates(firstPick.lat, firstPick.lng, "exif");
      } else if (firstExif?.gps) {
        await applyCoordinates(firstExif.gps.latitude, firstExif.gps.longitude, "exif");
      } else {
        const geo = await geoPromise;
        if (geo?.latitude && geo?.longitude) {
          await applyCoordinates(geo.latitude, geo.longitude, "geolocation");
        } else if (newPhotos.length > 0) {
          await processPhotoForGps(newPhotos[0]);
        }
      }

      setProcessing(false);
    } catch (err) {
      console.error("handleNativeGallery error:", err);
      setError("Gagal memproses foto. Silakan coba lagi.");
      setProcessing(false);
    }
  }

  async function handleSendEvidence() {
    const target = duplicateCheck.evidenceTarget;
    if (!target || evidenceFiles.length === 0) return;
    await duplicateCheck.submitEvidenceBatch(target.id, evidenceFiles, reporterName);
  }

  async function handleSubmit() {
    if (loading) return;
    setError("");

    if (locating) {
      setError("Tunggu hingga lokasi terdeteksi.");
      return;
    }
    if (geoError) {
      setError("Perbaiki error lokasi sebelum mengirim.");
      return;
    }
    const missing: string[] = [];
    if (!reporterName) {
      missing.push("Nama Lengkap");
    } else {
      const nameResult = validateNamaLengkap(reporterName);
      if (!nameResult.valid) {
        setReporterNameError(nameResult.error!);
        missing.push("Nama Lengkap (format tidak valid)");
      }
    }
    if (!phone) {
      missing.push("Nomor Telepon");
    } else {
      const phoneResult = validateIndonesianPhone(phone);
      if (!phoneResult.valid) {
        setPhoneError(phoneResult.error!);
        missing.push("Nomor Telepon (format tidak valid)");
      }
    }
    if (!roadName) missing.push("Nama Jalan");
    if (!district) missing.push("Kecamatan");
    if (!latitude || !longitude) missing.push("Koordinat lokasi");
    if (photos.length === 0) missing.push("Foto Kerusakan");
    if (missing.length > 0) {
      setError(`Lengkapi field berikut: ${missing.join(", ")}`);
      return;
    }

    const submitPhotos = photos.filter((_, i) => !skipIndexes.has(i));
    if (submitPhotos.length === 0) {
      setError("Tidak ada foto yang dapat dikirim karena semua foto sudah tercatat pada laporan lain.");
      return;
    }
    const submitQuality = qualityScoresArray.filter((_, i) => !skipIndexes.has(i));

    if (!captcha.token || !captcha.answer.trim()) {
      setError("Isi hasil verifikasi keamanan terlebih dahulu.");
      return;
    }

    setLoading(true);

    const controller = new AbortController();
    const timeoutId = setTimeout(() => controller.abort(), 120_000);

    try {
      const formData = new FormData();
      formData.append("reporter_name", reporterName);
      formData.append("phone", phone);
      formData.append("road_name", roadName);
      formData.append("district", district);
      formData.append("latitude", latitude);
      formData.append("longitude", longitude);
      submitPhotos.forEach((f, i) => {
        formData.append(`images[${i}]`, f as Blob);
        if (submitQuality[i]) {
          formData.append(`quality_scores[${i}]`, submitQuality[i]);
        }
      });
      if (description) formData.append("description", description);
      if (panjang) formData.append("kerusakan_panjang", panjang);
      if (lebar) formData.append("kerusakan_lebar", lebar);
      if (fullAddress) formData.append("full_address", fullAddress);
      formData.append("captcha_token", captcha.token);
      formData.append("captcha_answer", captcha.answer.trim());

      const res = await fetch(`${API_BASE_URL}/public/reports`, {
        method: "POST",
        headers: { "X-Device-ID": getDeviceId() },
        body: formData,
        signal: controller.signal,
      });

      clearTimeout(timeoutId);

      const json = await res.json();

      if (res.ok && json.success) {
        fetchRemaining();
        setConfirmed(false);
        setSuccess({
          reportCode: json.data?.report?.report_code ?? "",
          warnings: json.data?.warnings,
        });
      } else {
        if (json.error_code === "NO_VALID_PHOTOS") {
          setFraudModal({
            isOpen: true,
            status: "image_not_relevant",
            title: "Foto Tidak Relevan",
            message: json.message ?? "Foto tidak relevan dengan kerusakan jalan.",
          });
        } else if (
          json.error_code === "FINGERPRINT_LIMIT_EXCEEDED" ||
          json.error_code === "DEVICE_LIMIT_EXCEEDED" ||
          json.error_code === "IP_LIMIT_EXCEEDED"
        ) {
          fetchRemaining();
        } else if (isCaptchaError(json.error_code)) {
          // Soal lama sudah hangus/terpakai → sediakan soal baru otomatis.
          setCaptchaReset((n) => n + 1);
          setError(json.message ?? "Verifikasi keamanan gagal. Silakan coba lagi.");
        } else {
          setError(json.message ?? "Gagal mengirim laporan.");
        }
      }
    } catch (e) {
      if (e instanceof DOMException && e.name === "AbortError") {
        setError("Waktu tunggu habis. Silakan coba lagi.");
      } else {
        setError("Gagal terhubung ke server.");
      }
    } finally {
      clearTimeout(timeoutId);
      setLoading(false);
    }
  }

  if (!initialized) {
    return (
      <PublicLayout back="/">
        <main className="flex-1 flex items-center justify-center">
          <span className="w-8 h-8 border-2 border-[#1e40af]/30 border-t-[#1e40af] rounded-full animate-spin" />
        </main>
      </PublicLayout>
    );
  }

  if (success) {
    return (
      <PublicLayout>
        <main className="pb-4">
          <section className="bg-gradient-to-br from-[#1e40af] to-[#2e68d8] p-6 text-white">
            <h1 className="text-xl font-bold tracking-tight">Laporan Terkirim!</h1>
          </section>
          <div className="max-w-xl mx-auto px-4 mt-8 text-center">
            <div className="w-16 h-16 rounded-full bg-green-100 flex items-center justify-center mx-auto mb-4">
              <Icon name="check_circle" className="!text-3xl text-[#16A34A]" />
            </div>
            <p className="font-label-lg text-label-lg font-semibold text-[#0F172A] mb-2">
              Laporan berhasil dikirim
            </p>
            <p className="font-body-md text-body-md text-[#475569] mb-4">Kode laporan Anda:</p>
            <div className="bg-[#EEF2FF] border border-[#C7D2FE] rounded-lg px-6 py-4 mb-6">
              <p className="font-mono text-xl font-bold text-[#1e40af] tracking-wider">
                {success.reportCode}
              </p>
            </div>
            <p className="text-sm text-[#476788] mb-4">
              Simpan kode ini untuk melacak status laporan Anda.
            </p>
            {success.warnings?.length > 0 && (
              <div className="flex flex-col gap-1.5 bg-amber-50 border border-amber-200 rounded-lg px-4 py-3 mb-4 text-left">
                {success.warnings.map((w, i) => (
                  <p key={i} className="text-xs text-[#D97706] flex items-start gap-1.5">
                    <Icon name="warning" className="!text-[14px] shrink-0 mt-0.5" />
                    {w}
                  </p>
                ))}
              </div>
            )}
            <label className="flex items-center justify-center gap-2.5 mb-6 cursor-pointer select-none">
              <input
                type="checkbox"
                checked={confirmed}
                onChange={(e) => setConfirmed(e.target.checked)}
                className="w-4 h-4 rounded border-[#94A3B8] text-[#1e40af] focus:ring-[#1e40af]/20"
              />
              <span className="text-[13px] text-[#475569]">
                Saya sudah menyimpan kode laporan ini
              </span>
            </label>
            {confirmed && (
              <div className="flex flex-col gap-3 animate-fade-in">
                <Link
                  to="/lacak"
                  search={{ report_code: success.reportCode }}
                  className="w-full h-11 bg-gradient-to-r from-[#1e40af] to-[#2e68d8] text-white rounded-lg font-label-md text-label-md font-semibold flex items-center justify-center gap-2 hover:shadow-lg transition-all"
                >
                  <Icon name="search" className="!text-[20px]" />
                  Lacak Laporan
                </Link>
                <a
                  href="/lapor"
                  className="w-full h-11 border border-[#1e40af] text-[#1e40af] rounded-lg font-label-md text-label-md font-semibold flex items-center justify-center gap-2 hover:bg-blue-50 transition-all"
                >
                  <Icon name="add" className="!text-[20px]" />
                  Laporkan Lainnya
                </a>
              </div>
            )}
          </div>
        </main>
      </PublicLayout>
    );
  }

  if (isBlocked) {
    return (
      <PublicLayout back="/">
        <main className="flex-1 flex flex-col">
          <section className="bg-gradient-to-br from-[#1e40af] to-[#2e68d8] p-6 text-white">
            <h1 className="text-xl font-bold tracking-tight">Batas Upload Tercapai</h1>
          </section>
          <div className="flex-1 flex items-center justify-center px-4">
            <div className="text-center">
              <div className="w-16 h-16 rounded-full bg-amber-100 flex items-center justify-center mx-auto mb-4">
                <Icon name="hourglass" className="!text-3xl text-[#D97706]" />
              </div>
              <p className="font-label-lg text-label-lg font-semibold text-[#0F172A] mb-2">
                Anda telah mencapai batas upload harian
              </p>
              <p className="font-body-md text-body-md text-[#475569] mb-1">
                Maksimal 1 laporan per hari untuk pengguna umum.
              </p>
              <p className="font-body-md text-body-md text-[#475569] mb-1">
                Batas ini berlaku per perangkat. Mengganti akun tidak membantu.
              </p>
              <p className="font-body-md text-body-md text-[#475569] mb-6">
                Daftar atau login untuk mendapatkan kuota 5 laporan per hari.
              </p>
              <div className="flex flex-col gap-3 items-center">
                <Link
                  to="/daftar"
                  className="inline-flex h-11 px-6 min-w-[260px] bg-gradient-to-r from-[#1e40af] to-[#2e68d8] text-white rounded-lg font-label-md text-label-md font-semibold items-center justify-center gap-2 hover:shadow-lg transition-all"
                >
                  <Icon name="person_add" className="!text-[20px]" />
                  Daftar Akun (5 laporan/hari)
                </Link>
                <Link
                  to="/masuk"
                  className="inline-flex h-11 px-6 min-w-[260px] border border-[#1e40af] text-[#1e40af] rounded-lg font-label-md text-label-md font-semibold items-center justify-center gap-2 hover:bg-blue-50 transition-all"
                >
                  <Icon name="login" className="!text-[20px]" />
                  Login
                </Link>
                <Link
                  to="/"
                  className="text-sm text-[#475569] hover:text-[#1e40af] transition-colors"
                >
                  Kembali ke Beranda
                </Link>
              </div>
            </div>
          </div>
        </main>
      </PublicLayout>
    );
  }

  return (
    <PublicLayout back="/">
      <main className="pb-4">
        <section className="bg-gradient-to-br from-[#1e40af] to-[#2e68d8] p-6 text-white">
          <h1 className="text-xl font-bold tracking-tight">Laporkan Kerusakan Jalan</h1>
          <p className="text-sm text-blue-200 mt-1">Isi data kerusakan yang Anda temukan</p>
          <div className="mt-3 flex items-center gap-1.5 bg-white/15 rounded-full px-3 py-1.5 w-fit text-xs font-medium text-blue-100">
            <Icon name="assignment" className="!text-[14px]" />
            Sisa: 1 laporan hari ini per perangkat —{" "}
            <Link to="/daftar" className="underline">
              Daftar
            </Link>
          </div>
        </section>

        <div className="max-w-xl mx-auto px-4 mt-6">
          <div className="flex flex-col gap-4">
            <div className="flex flex-col gap-1.5">
              <label className="font-label-md text-label-md font-semibold text-[#0F172A]">
                Foto Kerusakan <span className="text-[#E11D48]">*</span>
              </label>

              {isNative ? (
                <>
                  {processing ? (
                    <div className="border-2 border-dashed border-[#c4c5d5] rounded-lg p-6 text-center">
                      <div className="flex flex-col items-center gap-2 py-4">
                        <span className="w-8 h-8 border-2 border-[#1e40af]/30 border-t-[#1e40af] rounded-full animate-spin" />
                        <p className="text-xs text-[#476788]">Memproses foto...</p>
                      </div>
                    </div>
                  ) : photos.length === 0 ? (
                    <>
                      <div className="flex gap-3">
                        <button
                          type="button"
                          onClick={handleNativeCamera}
                          className="flex-1 border-2 border-dashed border-[#c4c5d5] rounded-lg p-4 text-center hover:border-[#1e40af] hover:bg-blue-50/50 transition-colors cursor-pointer"
                        >
                          <div className="flex flex-col items-center gap-2">
                            <Icon name="camera_alt" className="!text-3xl text-[#757684]" />
                            <p className="text-sm text-[#757684]">Ambil Foto</p>
                          </div>
                        </button>
                        <button
                          type="button"
                          onClick={handleNativeGallery}
                          className="flex-1 border-2 border-dashed border-[#c4c5d5] rounded-lg p-4 text-center hover:border-[#1e40af] hover:bg-blue-50/50 transition-colors cursor-pointer"
                        >
                          <div className="flex flex-col items-center gap-2">
                            <Icon name="photo_library" className="!text-3xl text-[#757684]" />
                            <p className="text-sm text-[#757684]">Pilih dari Galeri</p>
                          </div>
                        </button>
                      </div>
                      <p className="text-[11px] text-[#64748B] text-center mt-1">
                        Maksimal 3 foto per laporan
                      </p>
                    </>
                  ) : (
                    <>
                      <div className="grid grid-cols-2 gap-2">
                        {photoPreviews.map((preview, idx) => (
                          <div
                            key={idx}
                            className="relative border border-[#c4c5d5] rounded-lg overflow-hidden"
                          >
                            {idx === 0 && (
                              <span className="absolute top-1 left-1 bg-[#1e40af] text-white text-[10px] px-1.5 py-0.5 rounded font-semibold z-10">
                                Utama
                              </span>
                            )}
                            <button
                              type="button"
                              onClick={() => removePhoto(idx)}
                              className="absolute top-1 right-1 bg-black/50 text-white rounded-full w-5 h-5 flex items-center justify-center text-xs z-10 hover:bg-black/70 transition-colors"
                            >
                              ✕
                            </button>
                            <img
                              src={preview}
                              alt={`Foto ${idx + 1}`}
                              className="w-full h-28 object-cover"
                            />
                            <p className="text-[10px] text-[#476788] truncate px-1 py-0.5 bg-gray-50">
                              {photos[idx]?.name}
                            </p>
                          </div>
                        ))}
                      </div>

                      <div className="flex gap-2 flex-wrap">
                        <button
                          type="button"
                          onClick={handleNativeCamera}
                          className="flex-1 h-10 border border-[#c4c5d5] rounded-lg text-xs text-[#475569] font-semibold hover:bg-gray-50 transition-colors cursor-pointer"
                        >
                          Ganti Foto
                        </button>
                            <button
                              type="button"
                              onClick={() => setShowAddPhotoChoice(true)}
                              className="flex-1 h-10 border border-[#c4c5d5] rounded-lg text-xs text-[#475569] font-semibold hover:bg-gray-50 transition-colors cursor-pointer"
                            >
                              {photos.length < 3
                                ? `Tambah Foto (${3 - photos.length} sisa)`
                                : "Pilih Ulang"}
                            </button>
                      </div>
                    </>
                  )}
                </>
              ) : isAndroidWeb ? (
                <>
                  {processing ? (
                    <div className="border-2 border-dashed border-[#c4c5d5] rounded-lg p-6 text-center">
                      <div className="flex flex-col items-center gap-2 py-4">
                        <span className="w-8 h-8 border-2 border-[#1e40af]/30 border-t-[#1e40af] rounded-full animate-spin" />
                        <p className="text-xs text-[#476788]">Memproses foto...</p>
                      </div>
                    </div>
                  ) : photos.length > 0 ? (
                    <>
                      <div className="grid grid-cols-2 gap-2">
                        {photoPreviews.map((preview, idx) => (
                          <div
                            key={idx}
                            className="relative border border-[#c4c5d5] rounded-lg overflow-hidden"
                          >
                            {idx === 0 && (
                              <span className="absolute top-1 left-1 bg-[#1e40af] text-white text-[10px] px-1.5 py-0.5 rounded font-semibold z-10">
                                Utama
                              </span>
                            )}
                            <button
                              type="button"
                              onClick={() => removePhoto(idx)}
                              className="absolute top-1 right-1 bg-black/50 text-white rounded-full w-5 h-5 flex items-center justify-center text-xs z-10 hover:bg-black/70 transition-colors"
                            >
                              ✕
                            </button>
                            <img
                              src={preview}
                              alt={`Foto ${idx + 1}`}
                              className="w-full h-28 object-cover"
                            />
                            <p className="text-[10px] text-[#476788] truncate px-1 py-0.5 bg-gray-50">
                              {photos[idx]?.name}
                            </p>
                          </div>
                        ))}
                      </div>
                      <button
                        type="button"
                        onClick={() => fileInputRef.current?.click()}
                        className="mt-2 w-full h-10 border border-[#c4c5d5] rounded-lg text-xs text-[#475569] font-semibold hover:bg-gray-50 transition-colors cursor-pointer"
                      >
                        Ambil Lagi
                      </button>
                    </>
                  ) : (
                    <button
                      type="button"
                      onClick={() => fileInputRef.current?.click()}
                      className="w-full border-2 border-dashed border-[#c4c5d5] rounded-lg p-6 text-center hover:border-[#1e40af] hover:bg-blue-50/50 transition-colors cursor-pointer"
                    >
                      <div className="flex flex-col items-center gap-2 py-4">
                        <Icon name="camera_alt" className="!text-4xl text-[#757684]" />
                        <p className="text-sm text-[#757684]">Ambil Foto dengan Kamera</p>
                        <p className="text-xs text-[#757684]">Kamera akan terbuka otomatis</p>
                      </div>
                    </button>
                  )}
                  <input
                    ref={fileInputRef}
                    type="file"
                    accept="image/*"
                    capture="environment"
                    onChange={handlePhotosChange}
                    className="hidden"
                  />

                  {cameraModel && (
                    <div className="flex items-center gap-1.5 text-[11px] text-[#476788] mt-1">
                      <Icon name="photo_camera" className="!text-[14px]" />
                      <span>Kamera: {cameraModel}</span>
                    </div>
                  )}
                </>
              ) : (
                <>
                  <div
                    onClick={() => fileInputRef.current?.click()}
                    className="border-2 border-dashed border-[#c4c5d5] rounded-lg p-4 text-center cursor-pointer hover:border-[#1e40af] hover:bg-blue-50/50 transition-colors"
                  >
                    {processing ? (
                      <div className="flex flex-col items-center gap-2 py-4">
                        <span className="w-8 h-8 border-2 border-[#1e40af]/30 border-t-[#1e40af] rounded-full animate-spin" />
                        <p className="text-xs text-[#476788]">Kompresi dan validasi foto...</p>
                      </div>
                    ) : photos.length > 0 ? (
                      <div>
                        <div className="grid grid-cols-2 gap-2">
                          {photoPreviews.map((preview, idx) => (
                            <div
                              key={idx}
                              className="relative border border-[#c4c5d5] rounded-lg overflow-hidden"
                            >
                              {idx === 0 && (
                                <span className="absolute top-1 left-1 bg-[#1e40af] text-white text-[10px] px-1.5 py-0.5 rounded font-semibold z-10">
                                  Utama
                                </span>
                              )}
                              <button
                                type="button"
                                onClick={(e) => {
                                  e.stopPropagation();
                                  removePhoto(idx);
                                }}
                                className="absolute top-1 right-1 bg-black/50 text-white rounded-full w-5 h-5 flex items-center justify-center text-xs z-10 hover:bg-black/70 transition-colors"
                              >
                                ✕
                              </button>
                              <img
                                src={preview}
                                alt={`Foto ${idx + 1}`}
                                className="w-full h-28 object-cover"
                              />
                              <p className="text-[10px] text-[#476788] truncate px-1 py-0.5 bg-gray-50">
                                {photos[idx]?.name}
                              </p>
                            </div>
                          ))}
                        </div>
                        {photos.length < 3 && (
                          <p className="text-xs text-[#1e40af] mt-2 flex items-center justify-center gap-1">
                            <Icon name="add_photo_alternate" className="!text-[14px]" />
                            Ketuk untuk tambah foto ({3 - photos.length} sisa)
                          </p>
                        )}
                      </div>
                    ) : (
                      <div className="flex flex-col items-center gap-2 py-4">
                        <Icon name="camera_alt" className="!text-4xl text-[#757684]" />
                        <p className="text-sm text-[#757684]">Ketuk untuk mengambil foto</p>
                        <p className="text-xs text-[#757684]">
                          {isCameraMode
                            ? "Kamera akan terbuka otomatis"
                            : "JPEG/PNG, maks 5 MB, maks 3 foto"}
                        </p>
                      </div>
                    )}
                  </div>
                  <input
                    ref={fileInputRef}
                    type="file"
                    multiple
                    accept="image/jpeg,image/png"
                    onChange={handlePhotosChange}
                    className="hidden"
                    {...cameraProps}
                  />

                  {cameraModel && (
                    <div className="flex items-center gap-1.5 text-[11px] text-[#476788] mt-1">
                      <Icon name="photo_camera" className="!text-[14px]" />
                      <span>Kamera: {cameraModel}</span>
                    </div>
                  )}
                </>
              )}

              {uploadWarnings.length > 0 && (
                <div className="flex flex-col gap-1.5 bg-amber-50 border border-amber-200 rounded-lg px-4 py-3">
                  {uploadWarnings.map((w, i) => (
                    <p key={i} className="text-xs text-[#D97706] flex items-start gap-1.5">
                      <Icon name="warning" className="!text-[14px] shrink-0 mt-0.5" />
                      {w}
                    </p>
                  ))}
                </div>
              )}
            </div>

            <DuplicateChecker
              checking={duplicateCheck.checking}
              activeReport={duplicateCheck.activeReport}
              nearestDistance={duplicateCheck.nearestDistance}
              photoResults={duplicateCheck.photoResults}
              summary={duplicateCheck.summary}
              addEvidenceState={duplicateCheck.addEvidenceState}
              addEvidenceMessage={duplicateCheck.addEvidenceMessage}
              evidenceLimitReached={duplicateCheck.evidenceLimitReached}
              hasFile={photos.length > 0}
              reporterName={reporterName}
              hasCoordinate={latitude !== "" && longitude !== ""}
              evidenceCount={evidenceFiles.length}
              onSendEvidence={() => handleSendEvidence()}
              onOverride={duplicateCheck.reset}
            />

            <div className="flex flex-col gap-1.5">
              <label className="font-label-md text-label-md font-semibold text-[#0F172A]">
                Nama Lengkap <span className="text-[#E11D48]">*</span>
              </label>
              <input
                value={reporterName}
                onChange={(e) => {
                  setReporterName(e.target.value);
                  setReporterNameError("");
                }}
                onBlur={handleNameBlur}
                placeholder="Nama Anda"
                className={`w-full h-11 px-4 border rounded-lg font-body-md text-body-md text-[#0F172A] placeholder:text-[#757684] bg-white focus:outline-none focus:ring-2 focus:ring-[#1e40af]/20 ${reporterNameError ? "border-[#E11D48]" : "border-[#c4c5d5]"}`}
              />
              {reporterNameError && (
                <p className="text-[11px] text-[#E11D48] flex items-center gap-1">
                  <Icon name="error" className="!text-[12px]" />
                  {reporterNameError}
                </p>
              )}
            </div>

            <div className="flex flex-col gap-1.5">
              <label className="font-label-md text-label-md font-semibold text-[#0F172A]">
                Nomor Telepon <span className="text-[#E11D48]">*</span>
              </label>
              <div className="relative flex items-center">
                <input
                  type="tel"
                  value={phone}
                  onChange={(e) => {
                    setPhone(e.target.value);
                    setPhoneError("");
                  }}
                  onBlur={handlePhoneBlur}
                  placeholder="08xxxxxxxxxx"
                  className={`w-full h-11 px-4 border rounded-lg font-body-md text-body-md text-[#0F172A] placeholder:text-[#757684] bg-white focus:outline-none focus:ring-2 focus:ring-[#1e40af]/20 ${phoneError ? "border-[#E11D48]" : "border-[#c4c5d5]"}`}
                />
              </div>
              {phoneError && (
                <p className="text-[11px] text-[#E11D48] flex items-center gap-1">
                  <Icon name="error" className="!text-[12px]" />
                  {phoneError}
                </p>
              )}
              <p className="text-[11px] text-[#64748B] flex items-center gap-1">
                <Icon name="info" className="!text-[12px]" />
                Contoh: 081234567890 atau +6281234567890
              </p>
            </div>

            <div className="flex flex-col gap-1.5">
              <label className="font-label-md text-label-md font-semibold text-[#0F172A]">
                Lokasi
              </label>
              <div className="flex gap-2">
                <div className="flex-1 h-11 px-4 border border-[#c4c5d5] rounded-lg font-body-md text-body-md text-[#0F172A] bg-gray-50 flex items-center gap-2">
                  {locating ? (
                    <>
                      <span className="w-4 h-4 border-2 border-[#1e40af]/30 border-t-[#1e40af] rounded-full animate-spin" />
                      <span className="text-sm text-[#476788]">{locatingMessage}</span>
                    </>
                  ) : (
                    <>
                      <Icon name="my_location" className="!text-[18px] text-[#16A34A]" />
                      <span className="text-sm text-[#0F172A]">
                        {latitude}, {longitude}
                      </span>
                      <span className="text-[10px] text-[#476788] ml-auto">
                        {locationSource === "exif"
                          ? "dari foto"
                          : locationSource === "geolocation"
                            ? "dari perangkat"
                            : ""}
                      </span>
                    </>
                  )}
                </div>
              </div>
              {geoError && (
                <p className="text-xs text-[#E11D48] flex items-center gap-1 mt-1">
                  <Icon name="warning" className="!text-[14px]" />
                  {geoError}
                </p>
              )}
            </div>

            <div className="flex flex-col gap-1.5">
              <label className="font-label-md text-label-md font-semibold text-[#0F172A]">
                Nama Jalan <span className="text-[#E11D48]">*</span>
              </label>
              {locationSource && (
                <p className="text-[11px] text-[#16A34A] flex items-center gap-1 mb-1">
                  <Icon name="check_circle" className="!text-[12px]" />
                  Terisi otomatis {locationSource === "exif"
                    ? "dari GPS foto"
                    : "dari lokasi Anda"}{" "}
                  — dapat diedit
                </p>
              )}
              {locationSource && !roadName && (
                <p className="text-[11px] text-[#D97706] flex items-center gap-1 mb-1">
                  <Icon name="warning" className="!text-[12px]" />
                  Nama jalan tidak ditemukan di database — ketik manual
                </p>
              )}
              <input
                value={roadName}
                onChange={(e) => setRoadName(e.target.value)}
                placeholder={
                  locationSource && !roadName ? "Ketik nama jalan..." : "Contoh: Jl. Raya Sidoarjo"
                }
                className="w-full h-11 px-4 border border-[#c4c5d5] rounded-lg font-body-md text-body-md text-[#0F172A] placeholder:text-[#757684] bg-white focus:outline-none focus:ring-2 focus:ring-[#1e40af]/20 focus:border-[#1e40af]"
              />
            </div>

            <div className="flex flex-col gap-1.5">
              <label className="font-label-md text-label-md font-semibold text-[#0F172A]">
                Kecamatan <span className="text-[#E11D48]">*</span>
              </label>
              {locationSource && (
                <p className="text-[11px] text-[#16A34A] flex items-center gap-1 mb-1">
                  <Icon name="check_circle" className="!text-[12px]" />
                  Terisi otomatis {locationSource === "exif"
                    ? "dari GPS foto"
                    : "dari lokasi Anda"}{" "}
                  — dapat diedit
                </p>
              )}
              <select
                value={district}
                onChange={(e) => setDistrict(e.target.value)}
                className="w-full h-11 px-4 border border-[#c4c5d5] rounded-lg font-body-md text-body-md text-[#0F172A] bg-white focus:outline-none focus:ring-2 focus:ring-[#1e40af]/20 focus:border-[#1e40af]"
              >
                <option value="">Pilih kecamatan</option>
                {DISTRICT_OPTIONS.map((d) => (
                  <option key={d} value={d}>
                    {d}
                  </option>
                ))}
              </select>
            </div>

            <div className="flex flex-col gap-1.5">
              <label className="font-label-md text-label-md font-semibold text-[#0F172A] flex items-center gap-1">
                Alamat Lengkap
                {locationSource && (
                  <span className="text-[10px] font-normal text-[#64748B] bg-[#F1F5F9] px-1.5 py-0.5 rounded">
                    otomatis
                  </span>
                )}
              </label>
              <div className="w-full px-4 py-2.5 border border-[#c4c5d5] rounded-lg font-body-md text-body-md text-[#0F172A] bg-gray-50 flex items-center gap-2 min-h-11">
                <Icon name="map" className="!text-[18px] text-[#476788] shrink-0" />
                {locating ? (
                  <span className="text-[#94A3B8]">Mengidentifikasi lokasi...</span>
                ) : fullAddress ? (
                  <span>{fullAddress}</span>
                ) : (
                  <span className="text-[#94A3B8]">Belum tersedia</span>
                )}
              </div>
            </div>

            <div className="flex flex-col gap-1.5">
              <label className="font-label-md text-label-md font-semibold text-[#0F172A]">
                Deskripsi (opsional)
              </label>
              <textarea
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                placeholder="Jelaskan kondisi kerusakan yang Anda lihat..."
                rows={3}
                className="w-full px-4 py-3 border border-[#c4c5d5] rounded-lg font-body-md text-body-md text-[#0F172A] placeholder:text-[#757684] bg-white focus:outline-none focus:ring-2 focus:ring-[#1e40af]/20 focus:border-[#1e40af] resize-none"
              />
            </div>

            <div className="flex flex-col gap-1.5">
              <label className="font-label-md text-label-md font-semibold text-[#0F172A]">
                Dimensi Kerusakan (opsional)
              </label>
              <p className="text-[11px] text-[#64748B] flex items-center gap-1 mb-1">
                <Icon name="info" className="!text-[12px]" />
                Perkiraan ukuran kerusakan
              </p>
              <div className="grid grid-cols-2 gap-2">
                <input
                  type="number"
                  value={panjang}
                  onChange={(e) => setPanjang(e.target.value)}
                  placeholder="Panjang (m)"
                  min="0.01"
                  max="100"
                  step="0.01"
                  className="w-full h-11 px-4 border border-[#c4c5d5] rounded-lg font-body-md text-body-md text-[#0F172A] placeholder:text-[#757684] bg-white focus:outline-none focus:ring-2 focus:ring-[#1e40af]/20 focus:border-[#1e40af]"
                />
                <input
                  type="number"
                  value={lebar}
                  onChange={(e) => setLebar(e.target.value)}
                  placeholder="Lebar (m)"
                  min="0.01"
                  max="100"
                  step="0.01"
                  className="w-full h-11 px-4 border border-[#c4c5d5] rounded-lg font-body-md text-body-md text-[#0F172A] placeholder:text-[#757684] bg-white focus:outline-none focus:ring-2 focus:ring-[#1e40af]/20 focus:border-[#1e40af]"
                />
              </div>
            </div>

            <SimpleCaptchaField
              purpose={CAPTCHA_PURPOSE_WARGA}
              resetSignal={captchaReset}
              disabled={loading}
              onChange={setCaptcha}
            />

            {error && (
              <div className="flex items-start gap-2.5 bg-red-50 border border-red-200 rounded-lg px-4 py-3">
                <Icon name="error" className="text-[#E11D48] !text-[18px] shrink-0 mt-0.5" />
                <p className="font-body-sm text-body-sm text-[#E11D48] leading-relaxed">{error}</p>
              </div>
            )}

            <button
              type="button"
              onClick={isEvidenceMode ? handleSendEvidence : handleSubmit}
              disabled={
                isEvidenceMode
                  ? !photos[0] || isEvidenceSending || duplicateCheck.evidenceLimitReached
                  : loading || locating || !canSubmit || dupBlocked
              }
              className="w-full h-12 bg-gradient-to-r from-[#1e40af] to-[#2e68d8] text-white rounded-xl font-label-md text-label-md font-semibold flex items-center justify-center gap-2 mt-2 hover:shadow-lg hover:shadow-[#1e40af]/25 active:scale-[0.98] transition-all disabled:opacity-50 disabled:cursor-not-allowed"
            >
              {isEvidenceMode && isEvidenceSending ? (
                <>
                  <span className="w-4 h-4 border-2 border-white/30 border-t-white rounded-full animate-spin" />
                  Mengirim bukti...
                </>
              ) : loading ? (
                <>
                  <span className="w-4 h-4 border-2 border-white/30 border-t-white rounded-full animate-spin" />
                  Mengirim...
                </>
              ) : (
                <>
                  <Icon name="send" className="!text-[20px]" />
                  {isEvidenceMode ? "Tambahkan Bukti Foto" : "Kirim Laporan"}
                </>
              )}
            </button>

            <FraudWarningModal
              isOpen={fraudModal.isOpen}
              status={fraudModal.status}
              title={fraudModal.title}
              message={fraudModal.message}
              onClose={closeFraudModal}
            />

            <ActionSheet
              isOpen={showAddPhotoChoice}
              onClose={() => setShowAddPhotoChoice(false)}
              title="Tambah Foto"
              options={[
                {
                  icon: "camera_alt",
                  label: "Ambil Foto",
                  onClick: async () => {
                    await handleNativeCameraAppend();
                    setShowAddPhotoChoice(false);
                  },
                },
                {
                  icon: "photo_library",
                  label: "Pilih dari Galeri",
                  onClick: async () => {
                    setShowAddPhotoChoice(false);
                    await handleNativeGallery();
                  },
                },
              ]}
            />
          </div>
        </div>
      </main>
    </PublicLayout>
  );
}
