// Downmixing and resampling happen in the 16 kHz AudioContext.
class RoomMic extends AudioWorkletProcessor {
  constructor() {
    super();
    this.samples = new Int16Array(1600);
    this.index = 0;
  }
  process(inputs) {
    const mono = inputs[0][0];
    if (mono) {
      for (const value of mono) {
        this.samples[this.index++] = Math.round(Math.max(-1, Math.min(1, value)) * 32767);
        if (this.index === this.samples.length) {
          this.port.postMessage(this.samples.buffer, [this.samples.buffer]);
          this.samples = new Int16Array(1600);
          this.index = 0;
        }
      }
    }
    return true;
  }
}
registerProcessor("room-mic", RoomMic);
