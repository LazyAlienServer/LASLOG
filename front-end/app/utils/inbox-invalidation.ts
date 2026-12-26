const channelName = 'laslog-inbox'
const unreadChanged = 'unread-changed'
let channel: BroadcastChannel | undefined
const listeners = new Set<() => void>()

export function listenForInboxInvalidation(invalidate: () => void) {
  if (typeof BroadcastChannel !== 'function') return
  listeners.add(invalidate)
  if (!channel) {
    channel = new BroadcastChannel(channelName)
    channel.onmessage = (event: MessageEvent<unknown>) => {
      if (event.data === unreadChanged)
        for (const listener of listeners) listener()
    }
  }
  return () => {
    listeners.delete(invalidate)
    if (!listeners.size) {
      channel?.close()
      channel = undefined
    }
  }
}

export function broadcastInboxInvalidation() {
  if (channel) channel.postMessage(unreadChanged)
  else if (typeof BroadcastChannel === 'function') {
    const sender = new BroadcastChannel(channelName)
    sender.postMessage(unreadChanged)
    sender.close()
  }
}
