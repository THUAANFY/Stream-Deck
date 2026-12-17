import type { VolumeController, VolumeState } from './volume-service'

export const CAMERA_UNAVAILABLE = 'Camera không khả dụng'

/** Global recording mute; app-specific call icons remain independent. */
export class DeviceControls {
  private revision = 0
  private mic: { available: boolean; muted: boolean | null; reason: string | null } = {
    available: false,
    muted: null,
    reason: 'Đang đọc mic Windows'
  }
  private busy = false
  private closed = false
  private lastMicRevision = -1
  private readonly unsubscribe?: () => void
  private readonly microphone: VolumeController | undefined
  private readonly changed: () => void

  constructor(microphone: VolumeController | undefined, changed: () => void) {
    this.microphone = microphone
    this.changed = changed
    this.unsubscribe = microphone?.subscribe(
      (state) => this.update(state),
      (error) => this.failed(error)
    )
    if (!microphone) this.mic.reason = 'Mic không khả dụng'
  }

  snapshot(): object {
    return {
      type: 'device_state',
      revision: this.revision,
      microphone: this.mic,
      // Disabled legacy field lets older Android clients read the microphone snapshot.
      camera: { available: false, active: null, reason: CAMERA_UNAVAILABLE }
    }
  }

  private update(state: VolumeState): void {
    if (this.closed || state.revision <= this.lastMicRevision) return
    this.lastMicRevision = state.revision
    const changed = !this.mic.available || this.mic.muted !== state.muted
    this.mic = { available: true, muted: state.muted, reason: null }
    if (changed) {
      ++this.revision
      this.changed()
    }
  }

  private failed(error: string): void {
    if (this.closed) return
    const reason = error.slice(0, 160)
    const changed = this.mic.available || this.mic.reason !== reason
    this.mic = { available: false, muted: null, reason }
    if (changed) {
      ++this.revision
      this.changed()
    }
  }

  watch(enabled: boolean): void {
    this.microphone?.watch(enabled)
  }

  async refresh(): Promise<void> {
    await this.refreshMic()
  }

  private async refreshMic(): Promise<void> {
    if (!this.microphone) return
    try {
      this.update(await this.microphone.getState())
    } catch (error) {
      this.failed(error instanceof Error ? error.message : 'Không đọc được mic Windows')
    }
  }

  async run(action: string): Promise<void> {
    if (action !== 'toggle_microphone') throw new Error('Lệnh thiết bị không hợp lệ')
    if (!this.microphone || this.closed) throw new Error('Mic không khả dụng')
    if (this.busy) throw new Error('Mic đang chờ Windows')
    this.busy = true
    try {
      const before = await this.microphone.getState()
      this.update(before)
      const actual = await this.microphone.setMuted(!before.muted)
      this.update(actual)
      if (actual.muted === before.muted)
        throw new Error('Windows chưa đổi trạng thái mic. Hãy thử lại.')
    } catch (error) {
      this.failed(error instanceof Error ? error.message : 'Không điều khiển được mic Windows')
      throw error
    } finally {
      this.busy = false
    }
  }

  close(): void {
    this.closed = true
    this.watch(false)
    this.unsubscribe?.()
  }
}
