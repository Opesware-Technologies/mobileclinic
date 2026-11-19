/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Emergency Audio Alarm Service (Web Audio API)
 * Developed by Opes Health Systems
 */

import { EmergencyCode } from '../types/index.ts';

class EmergencyAudioAlarmService {
  private audioCtx: AudioContext | null = null;
  private osc1: OscillatorNode | null = null;
  private osc2: OscillatorNode | null = null;
  private gainNode: GainNode | null = null;
  private intervalTimer: number | null = null;
  private isMuted: boolean = false;
  private isPlaying: boolean = false;
  private currentCode: EmergencyCode | null = null;

  private initContext() {
    if (!this.audioCtx) {
      const AudioContextClass = window.AudioContext || (window as any).webkitAudioContext;
      if (AudioContextClass) {
        this.audioCtx = new AudioContextClass();
      }
    }
    if (this.audioCtx && this.audioCtx.state === 'suspended') {
      this.audioCtx.resume();
    }
  }

  public playCodeAlarm(code: EmergencyCode) {
    if (this.isMuted) return;
    this.stopAlarm();
    this.initContext();
    if (!this.audioCtx) return;

    this.isPlaying = true;
    this.currentCode = code;

    const ctx = this.audioCtx;
    this.gainNode = ctx.createGain();
    this.gainNode.gain.setValueAtTime(0.18, ctx.currentTime);
    this.gainNode.connect(ctx.destination);

    if (code === 'code_blue') {
      // Urgent alternating dual-tone medical resuscitation alarm (880Hz / 660Hz)
      let toggle = false;
      this.osc1 = ctx.createOscillator();
      this.osc1.type = 'sawtooth';
      this.osc1.frequency.setValueAtTime(880, ctx.currentTime);
      this.osc1.connect(this.gainNode);
      this.osc1.start();

      this.intervalTimer = window.setInterval(() => {
        if (!this.osc1 || !this.gainNode || !this.audioCtx) return;
        toggle = !toggle;
        const now = this.audioCtx.currentTime;
        const freq = toggle ? 880 : 660;
        this.osc1.frequency.setTargetAtTime(freq, now, 0.05);
        this.gainNode.gain.setValueAtTime(toggle ? 0.22 : 0.16, now);
      }, 350);

    } else if (code === 'code_red') {
      // Rapid warbling fire / disaster evacuation siren
      this.osc1 = ctx.createOscillator();
      this.osc1.type = 'triangle';
      this.osc1.frequency.setValueAtTime(600, ctx.currentTime);
      this.osc1.connect(this.gainNode);
      this.osc1.start();

      let up = true;
      this.intervalTimer = window.setInterval(() => {
        if (!this.osc1 || !this.audioCtx) return;
        up = !up;
        const now = this.audioCtx.currentTime;
        this.osc1.frequency.setTargetAtTime(up ? 1100 : 550, now, 0.12);
      }, 220);

    } else {
      // High-priority pulsed alert (Trauma, Code Yellow, Code Pink)
      this.osc1 = ctx.createOscillator();
      this.osc1.type = 'sine';
      this.osc1.frequency.setValueAtTime(740, ctx.currentTime);
      this.osc1.connect(this.gainNode);
      this.osc1.start();

      let pulse = false;
      this.intervalTimer = window.setInterval(() => {
        if (!this.gainNode || !this.audioCtx) return;
        pulse = !pulse;
        const now = this.audioCtx.currentTime;
        this.gainNode.gain.setTargetAtTime(pulse ? 0.2 : 0.0, now, 0.04);
      }, 180);
    }
  }

  public stopAlarm() {
    if (this.intervalTimer) {
      window.clearInterval(this.intervalTimer);
      this.intervalTimer = null;
    }
    if (this.osc1) {
      try {
        this.osc1.stop();
        this.osc1.disconnect();
      } catch (e) {
        // already stopped
      }
      this.osc1 = null;
    }
    if (this.osc2) {
      try {
        this.osc2.stop();
        this.osc2.disconnect();
      } catch (e) {
        // already stopped
      }
      this.osc2 = null;
    }
    if (this.gainNode) {
      try {
        this.gainNode.disconnect();
      } catch (e) {
        // already disconnected
      }
      this.gainNode = null;
    }
    this.isPlaying = false;
    this.currentCode = null;
  }

  public toggleMute(): boolean {
    this.isMuted = !this.isMuted;
    if (this.isMuted && this.isPlaying) {
      this.stopAlarm();
    }
    return this.isMuted;
  }

  public getMutedStatus(): boolean {
    return this.isMuted;
  }

  public getIsPlaying(): boolean {
    return this.isPlaying;
  }

  public getCurrentCode(): EmergencyCode | null {
    return this.currentCode;
  }

  // Play single short confirmation chime
  public playAcknowledgmentChime() {
    this.initContext();
    if (!this.audioCtx || this.isMuted) return;
    const ctx = this.audioCtx;
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(523.25, ctx.currentTime); // C5
    osc.frequency.setValueAtTime(659.25, ctx.currentTime + 0.1); // E5
    osc.frequency.setValueAtTime(783.99, ctx.currentTime + 0.2); // G5
    gain.gain.setValueAtTime(0.15, ctx.currentTime);
    gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.4);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start();
    osc.stop(ctx.currentTime + 0.45);
  }
}

export const audioAlarmService = new EmergencyAudioAlarmService();
