// The audio path is local: mic -> worklet -> loopback Vosk, Piper -> speaker.
export class RoomAudio {
  constructor(onWords, onState) {
    this.onWords = onWords;
    this.onState = onState;
    this.session = 0;
    this.playback = 0;
    this.paused = false;
    this.buffer = [];
    this.remaining = 0;
    window.speechSynthesis?.getVoices();
  }

  async enableSound() {
    if (!this.context || this.context.state === "closed") {
      this.context = new AudioContext({ sampleRate: 16000 });
    }
    if (this.context.state !== "running") await this.context.resume();
  }

  async listen() {
    const id = ++this.session;
    try {
      await this.enableSound();
      if (id !== this.session) return;
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: { channelCount: 1, echoCancellation: true, noiseSuppression: true, autoGainControl: true }
      });
      if (id !== this.session) {
        stream.getTracks().forEach(track => track.stop());
        return;
      }
      this.stream = stream;
      stream.getAudioTracks()[0].onended = () => {
        if (id === this.session) this.mute("Microphone disconnected");
      };
      if (!this.loaded) {
        await this.context.audioWorklet.addModule(new URL("./pcm.js", import.meta.url));
        this.loaded = true;
      }
      if (id !== this.session) return;
      const socket = this.socket = new WebSocket("ws://" + location.host + "/api/listen");
      socket.onopen = () => {
        if (id !== this.session) return;
        this.node = new AudioWorkletNode(this.context, "room-mic");
        this.node.port.onmessage = ({ data }) => {
          if (this.paused || socket.readyState !== WebSocket.OPEN || socket.bufferedAmount >= 32000) return;
          // Avoid decoding continuous silence. Keep 300 ms of lead-in and
          // enough silence after the last word for Vosk to finish the phrase.
          const samples = new Int16Array(data);
          if (samples.some(sample => Math.abs(sample) > 110)) this.remaining = 18;
          if (!this.remaining) {
            this.buffer.push(data);
            if (this.buffer.length > 3) this.buffer.shift();
            return;
          }
          for (const previous of this.buffer) socket.send(previous);
          this.buffer.length = 0;
          this.remaining--;
          socket.send(data);
        };
        this.input = this.context.createMediaStreamSource(stream);
        this.input.connect(this.node);
        this.node.connect(this.context.destination); // Output is silent.
        this.onState(true);
      };
      socket.onmessage = ({ data }) => {
        if (!this.paused && id === this.session) this.onWords(data);
      };
      socket.onclose = () => {
        if (id === this.session) this.mute("Voice service disconnected. Restart listening.");
      };
    } catch (error) {
      if (id === this.session) this.mute(error.name === "NotAllowedError"
        ? "Allow microphone access in your browser." : "Check the microphone and use Chrome or Edge.");
    }
  }

  mute(reason = "") {
    ++this.session;
    this.buffer.length = this.remaining = 0;
    this.input?.disconnect();
    this.node?.disconnect();
    this.stream?.getTracks().forEach(track => track.stop());
    this.socket?.close();
    this.onState(false, reason);
  }

  pause(value) {
    this.paused = value;
    this.buffer.length = this.remaining = 0;
    if (this.socket?.readyState === WebSocket.OPEN) this.socket.send("reset");
  }

  stop() {
    ++this.playback;
    this.controller?.abort();
    this.source?.stop();
    this.cancelBuiltIn?.();
  }

  async builtIn(text) {
    if (!this.systemVoice) return false;
    const voice = window.speechSynthesis?.getVoices().find(v => v.localService && /^en[-_]/i.test(v.lang));
    if (!voice) return false;
    return new Promise(resolve => {
      const utterance = new SpeechSynthesisUtterance(text);
      utterance.voice = voice;
      utterance.lang = voice.lang;
      const finish = success => {
        clearTimeout(timeout);
        utterance.onend = utterance.onerror = null;
        this.cancelBuiltIn = null;
        resolve(success);
      };
      const timeout = setTimeout(() => { finish(false); speechSynthesis.cancel(); }, 35000);
      this.cancelBuiltIn = () => { finish(true); speechSynthesis.cancel(); };
      utterance.onend = () => finish(true);
      utterance.onerror = () => finish(false);
      speechSynthesis.speak(utterance);
    });
  }

  async say(text) {
    this.stop();
    const id = this.playback;
    this.controller = new AbortController();
    const parts = text.slice(0, 1550).match(/.{1,190}(?:[.!?]\s+|\s+|$)|.{1,190}/gs) || [];
    for (const part of parts) {
      if (id !== this.playback) return;
      if (await this.builtIn(part)) continue;
      if (id !== this.playback) return;
      const res = await fetch("/api/speak", { method: "POST", body: part,
        signal: AbortSignal.any([this.controller.signal, AbortSignal.timeout(30000)]) });
      if (!res.ok) throw new Error("Speaker offline");
      const buffer = await this.context.decodeAudioData(await res.arrayBuffer());
      if (id !== this.playback) return;
      await new Promise(resolve => {
        this.source = this.context.createBufferSource();
        this.source.buffer = buffer;
        this.source.connect(this.context.destination);
        this.source.onended = resolve;
        this.source.start();
      });
      this.source = null;
    }
  }
}
