/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Camera Barcode & QR Scanner Modal
 * Opes Health Systems
 */

import React, { useState, useRef, useEffect, useCallback } from 'react';
import {
  Camera,
  ScanLine,
  X,
  Upload,
  RefreshCw,
  Flashlight,
  FlashlightOff,
  SwitchCamera,
  CheckCircle2,
  AlertCircle,
  Keyboard,
  Sparkles,
  UserCheck,
} from 'lucide-react';
import { Patient, Language } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';

interface CameraBarcodeScannerModalProps {
  language?: Language;
  onPatientDetected: (patient: Patient) => void;
  onClose: () => void;
}

export const CameraBarcodeScannerModal: React.FC<CameraBarcodeScannerModalProps> = ({
  language = 'en',
  onPatientDetected,
  onClose,
}) => {
  const videoRef = useRef<HTMLVideoElement>(null);
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const animationFrameRef = useRef<number | null>(null);

  const [cameraActive, setCameraActive] = useState<boolean>(false);
  const [cameraError, setCameraError] = useState<string | null>(null);
  const [facingMode, setFacingMode] = useState<'environment' | 'user'>('environment');
  const [torchOn, setTorchOn] = useState<boolean>(false);
  const [torchSupported, setTorchSupported] = useState<boolean>(false);
  const [detectedPatient, setDetectedPatient] = useState<Patient | null>(null);
  const [manualCode, setManualCode] = useState<string>('');
  const [isProcessing, setIsProcessing] = useState<boolean>(false);

  const patients = offlineDb.getPatients();

  // Play audio chime when barcode is recognized
  const playSuccessChime = useCallback(() => {
    try {
      const AudioCtx = window.AudioContext || (window as any).webkitAudioContext;
      if (AudioCtx) {
        const ctx = new AudioCtx();
        const osc = ctx.createOscillator();
        const gain = ctx.createGain();
        osc.type = 'sine';
        osc.frequency.setValueAtTime(880, ctx.currentTime); // A5
        osc.frequency.exponentialRampToValueAtTime(1320, ctx.currentTime + 0.12); // E6
        gain.gain.setValueAtTime(0.15, ctx.currentTime);
        gain.gain.exponentialRampToValueAtTime(0.01, ctx.currentTime + 0.25);
        osc.connect(gain);
        gain.connect(ctx.destination);
        osc.start();
        osc.stop(ctx.currentTime + 0.25);
      }
      if (typeof navigator !== 'undefined' && 'vibrate' in navigator) {
        navigator.vibrate([40, 50, 40]);
      }
    } catch (e) {
      // AudioContext not permitted or muted
    }
  }, []);

  // Process raw barcode string (supports JSON health cards, clinic number, patient ID, name)
  const handleRawBarcode = useCallback(
    (rawVal: string) => {
      if (isProcessing) return;
      const text = rawVal.trim();
      if (!text) return;

      setIsProcessing(true);

      let targetId = text;
      let targetClinicNum = text;

      // Handle JSON payload from PatientQRCodeModal
      try {
        if (text.startsWith('{') && text.endsWith('}')) {
          const parsed = JSON.parse(text);
          if (parsed.id) targetId = parsed.id;
          if (parsed.clinicNumber) targetClinicNum = parsed.clinicNumber;
        }
      } catch (e) {
        // Plain barcode text
      }

      // Search local SQLite patient registry
      const matched = patients.find(
        (p) =>
          p.id.toLowerCase() === targetId.toLowerCase() ||
          p.clinicNumber.toLowerCase() === targetClinicNum.toLowerCase() ||
          p.fullName.toLowerCase().includes(text.toLowerCase()) ||
          p.phone.includes(text)
      );

      if (matched) {
        playSuccessChime();
        setDetectedPatient(matched);
        // Short pause to show confirmed match animation before closing
        setTimeout(() => {
          onPatientDetected(matched);
          onClose();
        }, 800);
      } else {
        setCameraError(`Barcode read "${text}", but no matching patient was found in local database.`);
        setIsProcessing(false);
      }
    },
    [patients, isProcessing, playSuccessChime, onPatientDetected, onClose]
  );

  // Stop camera tracks cleanly
  const stopCamera = useCallback(() => {
    if (animationFrameRef.current) {
      cancelAnimationFrame(animationFrameRef.current);
      animationFrameRef.current = null;
    }
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    }
    setCameraActive(false);
    setTorchOn(false);
  }, []);

  // Start device camera
  const startCamera = useCallback(async () => {
    stopCamera();
    setCameraError(null);

    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
      setCameraError('Camera API (getUserMedia) is not available in this browser environment.');
      return;
    }

    try {
      const constraints: MediaStreamConstraints = {
        video: {
          facingMode: { ideal: facingMode },
          width: { ideal: 1280 },
          height: { ideal: 720 },
        },
        audio: false,
      };

      const stream = await navigator.mediaDevices.getUserMedia(constraints);
      streamRef.current = stream;

      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        videoRef.current.setAttribute('playsinline', 'true'); // essential for iOS Safari
        await videoRef.current.play();
        setCameraActive(true);

        // Check torch capability
        const track = stream.getVideoTracks()[0];
        const capabilities: any = track.getCapabilities?.();
        if (capabilities && capabilities.torch) {
          setTorchSupported(true);
        } else {
          setTorchSupported(false);
        }
      }
    } catch (err: any) {
      console.warn('Camera access error:', err);
      let message = 'Could not access camera. Please allow camera permissions or test using sample badges below.';
      if (err.name === 'NotAllowedError' || err.name === 'PermissionDeniedError') {
        message = 'Camera permission was denied. You can allow camera access in your browser settings or upload a barcode image.';
      } else if (err.name === 'NotFoundError' || err.name === 'DevicesNotFoundError') {
        message = 'No video camera device was found on this system.';
      }
      setCameraError(message);
      setCameraActive(false);
    }
  }, [facingMode, stopCamera]);

  // Torch toggle
  const toggleTorch = async () => {
    if (!streamRef.current) return;
    const track = streamRef.current.getVideoTracks()[0];
    if (track && torchSupported) {
      try {
        const next = !torchOn;
        await (track as any).applyConstraints({
          advanced: [{ torch: next }],
        });
        setTorchOn(next);
      } catch (e) {
        console.warn('Failed to toggle torch', e);
      }
    }
  };

  // Flip camera (environment vs user)
  const toggleFacingMode = () => {
    setFacingMode((prev) => (prev === 'environment' ? 'user' : 'environment'));
  };

  // Continuous frame scanner loop using BarcodeDetector API if available
  useEffect(() => {
    if (!cameraActive || isProcessing) return;

    let detector: any = null;
    const hasBarcodeDetector = 'BarcodeDetector' in window;

    if (hasBarcodeDetector) {
      try {
        detector = new (window as any).BarcodeDetector({
          formats: [
            'qr_code',
            'code_128',
            'code_39',
            'ean_13',
            'ean_8',
            'upc_a',
            'upc_e',
            'data_matrix',
            'pdf417',
          ],
        });
      } catch (e) {
        console.warn('BarcodeDetector format error', e);
      }
    }

    let isScanning = true;

    const scanFrame = async () => {
      if (!isScanning) return;

      if (videoRef.current && videoRef.current.readyState === videoRef.current.HAVE_ENOUGH_DATA) {
        if (detector) {
          try {
            const barcodes = await detector.detect(videoRef.current);
            if (barcodes && barcodes.length > 0) {
              const detectedValue = barcodes[0].rawValue;
              if (detectedValue) {
                isScanning = false;
                handleRawBarcode(detectedValue);
                return;
              }
            }
          } catch (err) {
            // Frame processing dropped
          }
        }
      }

      animationFrameRef.current = requestAnimationFrame(scanFrame);
    };

    animationFrameRef.current = requestAnimationFrame(scanFrame);

    return () => {
      isScanning = false;
      if (animationFrameRef.current) {
        cancelAnimationFrame(animationFrameRef.current);
      }
    };
  }, [cameraActive, isProcessing, handleRawBarcode]);

  // Start camera on mount & change facing mode
  useEffect(() => {
    startCamera();
    return () => {
      stopCamera();
    };
  }, [facingMode, startCamera, stopCamera]);

  // Handle image upload from file or device photo library
  const handleImageUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    const img = new Image();
    const reader = new FileReader();

    reader.onload = (event) => {
      img.onload = async () => {
        if ('BarcodeDetector' in window) {
          try {
            const detector = new (window as any).BarcodeDetector({
              formats: ['qr_code', 'code_128', 'code_39', 'ean_13', 'upc_a'],
            });
            const barcodes = await detector.detect(img);
            if (barcodes && barcodes.length > 0) {
              handleRawBarcode(barcodes[0].rawValue);
              return;
            }
          } catch (err) {
            console.warn('Detector error on uploaded image', err);
          }
        }
        setCameraError('No barcode pattern could be decoded from this image file.');
      };
      img.src = event.target?.result as string;
    };
    reader.readAsDataURL(file);
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/70 backdrop-blur-xs">
      <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-lg w-full p-6 shadow-2xl border border-slate-200 dark:border-slate-800 space-y-4 max-h-[92vh] overflow-y-auto">
        {/* Header */}
        <div className="flex items-center justify-between pb-3 border-b border-slate-100 dark:border-slate-800">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-lg bg-teal-50 dark:bg-teal-950 text-teal-600 dark:text-teal-400 flex items-center justify-center">
              <Camera className="w-4 h-4" />
            </div>
            <div>
              <h3 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <span>Camera Barcode Scanner</span>
                <span className="text-[10px] uppercase font-bold tracking-wider px-2 py-0.5 rounded-full bg-teal-100 dark:bg-teal-950 text-teal-800 dark:text-teal-300">
                  Live Feed
                </span>
              </h3>
              <p className="text-[11px] text-slate-500">
                Point camera at Patient QR Health Card or Barcode Wristband
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="p-1 text-slate-400 hover:text-slate-600 dark:hover:text-slate-200 cursor-pointer rounded-lg"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Viewfinder Area */}
        <div className="relative bg-slate-950 rounded-2xl overflow-hidden aspect-4/3 flex flex-col items-center justify-center text-center border-2 border-slate-800 shadow-inner">
          {/* Video Stream */}
          <video
            ref={videoRef}
            className={`w-full h-full object-cover transition-opacity duration-300 ${
              cameraActive ? 'opacity-100' : 'opacity-0'
            }`}
            autoPlay
            playsInline
            muted
          />

          <canvas ref={canvasRef} className="hidden" />

          {/* Optical Targeting Reticle Overlay */}
          {cameraActive && !detectedPatient && (
            <div className="absolute inset-0 pointer-events-none flex flex-col items-center justify-center p-6">
              <div className="w-56 h-56 border-2 border-teal-400/90 rounded-2xl relative flex items-center justify-center shadow-[0_0_20px_rgba(45,212,191,0.25)]">
                {/* 4 Corner brackets */}
                <div className="absolute -top-1 -left-1 w-5 h-5 border-t-3 border-l-3 border-teal-300 rounded-tl-lg" />
                <div className="absolute -top-1 -right-1 w-5 h-5 border-t-3 border-r-3 border-teal-300 rounded-tr-lg" />
                <div className="absolute -bottom-1 -left-1 w-5 h-5 border-b-3 border-l-3 border-teal-300 rounded-bl-lg" />
                <div className="absolute -bottom-1 -right-1 w-5 h-5 border-b-3 border-r-3 border-teal-300 rounded-br-lg" />

                {/* Animated Scanning Laser Line */}
                <div className="w-full h-0.5 bg-gradient-to-r from-teal-400 via-emerald-300 to-teal-400 shadow-[0_0_12px_#2dd4bf] animate-bounce" />
              </div>

              <span className="text-[11px] text-teal-200 font-mono mt-4 bg-slate-950/80 px-3 py-1 rounded-full border border-teal-500/30 backdrop-blur-xs">
                Align QR Code / Barcode within frame
              </span>
            </div>
          )}

          {/* Success Recognition Overlay */}
          {detectedPatient && (
            <div className="absolute inset-0 bg-emerald-950/85 backdrop-blur-xs flex flex-col items-center justify-center p-4 text-white space-y-2 z-20 animate-fade-in">
              <CheckCircle2 className="w-12 h-12 text-emerald-400 animate-pulse" />
              <div className="text-lg font-bold">{detectedPatient.fullName}</div>
              <div className="font-mono text-xs text-emerald-200 bg-emerald-900/60 px-3 py-1 rounded-full">
                {detectedPatient.clinicNumber} · {detectedPatient.village}
              </div>
              <div className="text-xs text-emerald-300">
                Opening patient record in directory...
              </div>
            </div>
          )}

          {/* Fallback View when camera is loading or stopped */}
          {!cameraActive && (
            <div className="absolute inset-0 flex flex-col items-center justify-center p-6 text-center text-slate-400 space-y-3">
              <ScanLine className="w-12 h-12 text-teal-500/60 animate-pulse" />
              <div className="text-xs max-w-xs leading-relaxed">
                {cameraError || 'Activating live camera feed...'}
              </div>
              <button
                type="button"
                onClick={startCamera}
                className="px-3 py-1.5 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold flex items-center gap-1.5 transition cursor-pointer"
              >
                <RefreshCw className="w-3.5 h-3.5" />
                <span>Retry Camera</span>
              </button>
            </div>
          )}

          {/* On-Screen Camera Controls Ribbon */}
          {cameraActive && (
            <div className="absolute bottom-3 right-3 flex items-center gap-2 z-10">
              {torchSupported && (
                <button
                  type="button"
                  onClick={toggleTorch}
                  title="Toggle Camera Flashlight"
                  className={`p-2 rounded-full backdrop-blur-md border transition cursor-pointer ${
                    torchOn
                      ? 'bg-amber-500 text-white border-amber-400 shadow-md'
                      : 'bg-black/60 text-white border-white/20 hover:bg-black/80'
                  }`}
                >
                  {torchOn ? <Flashlight className="w-4 h-4" /> : <FlashlightOff className="w-4 h-4" />}
                </button>
              )}

              <button
                type="button"
                onClick={toggleFacingMode}
                title="Switch between front and back camera"
                className="p-2 rounded-full bg-black/60 text-white border border-white/20 hover:bg-black/80 backdrop-blur-md transition cursor-pointer"
              >
                <SwitchCamera className="w-4 h-4" />
              </button>
            </div>
          )}
        </div>

        {/* Diagnostic alert banner */}
        {cameraError && (
          <div className="p-3 rounded-xl bg-amber-50 dark:bg-amber-950/40 border border-amber-200 dark:border-amber-800 text-amber-800 dark:text-amber-200 text-xs flex items-start gap-2">
            <AlertCircle className="w-4 h-4 text-amber-600 shrink-0 mt-0.5" />
            <div className="flex-1">
              <span>{cameraError}</span>
            </div>
          </div>
        )}

        {/* Alternative Scanning Methods (Upload Photo or Manual Input) */}
        <div className="space-y-3 pt-1">
          {/* File Upload Option */}
          <div className="flex items-center gap-2">
            <label className="flex-1 flex items-center justify-center gap-2 py-2 px-3 rounded-xl border border-slate-200 dark:border-slate-700 hover:bg-slate-50 dark:hover:bg-slate-800 text-xs font-semibold text-slate-700 dark:text-slate-300 cursor-pointer transition">
              <Upload className="w-3.5 h-3.5 text-teal-600" />
              <span>Scan from Photo / Image File</span>
              <input
                type="file"
                accept="image/*"
                capture="environment"
                onChange={handleImageUpload}
                className="hidden"
              />
            </label>
          </div>

          {/* Fast Buffer Input for Laser Barcode Gun */}
          <form
            onSubmit={(e) => {
              e.preventDefault();
              handleRawBarcode(manualCode);
            }}
            className="flex gap-2"
          >
            <div className="relative flex-1">
              <Keyboard className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={manualCode}
                onChange={(e) => setManualCode(e.target.value)}
                placeholder="Or type clinic ID / paste barcode (e.g. MC-2026-081)..."
                className="w-full pl-8 pr-3 py-2 text-xs rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-mono focus:outline-none focus:ring-2 focus:ring-teal-500"
              />
            </div>
            <button
              type="submit"
              className="px-4 py-2 bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold rounded-xl shadow-xs transition shrink-0 cursor-pointer"
            >
              Lookup
            </button>
          </form>

          {/* Quick-Scan Demo Badges */}
          <div className="pt-2 border-t border-slate-100 dark:border-slate-800 space-y-2">
            <div className="flex items-center justify-between text-[11px] font-semibold text-slate-500">
              <span className="flex items-center gap-1">
                <Sparkles className="w-3 h-3 text-teal-600" />
                <span>Simulate Scanning Field Patient Barcodes:</span>
              </span>
              <span className="text-[10px] text-slate-400">Click any to test instant match</span>
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
              {patients.slice(0, 6).map((p) => (
                <button
                  key={p.id}
                  type="button"
                  onClick={() => handleRawBarcode(p.clinicNumber)}
                  className="p-2 rounded-xl border border-slate-200 dark:border-slate-700 hover:border-teal-500 bg-slate-50 dark:bg-slate-800/50 hover:bg-teal-50/50 dark:hover:bg-teal-950/30 text-left transition cursor-pointer"
                >
                  <div className="font-bold text-xs text-slate-900 dark:text-white truncate">
                    {p.fullName}
                  </div>
                  <div className="flex items-center justify-between text-[10px] mt-0.5">
                    <span className="font-mono text-teal-600 dark:text-teal-400 font-semibold">
                      {p.clinicNumber}
                    </span>
                    <span className="text-slate-400 truncate max-w-[65px]">{p.village}</span>
                  </div>
                </button>
              ))}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
