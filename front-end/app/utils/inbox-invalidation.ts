const channelName = 'laslog-inbox'
const unreadChanged = 'unread-changed'
let channel: BroadcastChannel | undefined

export function listenForInboxInvalidation(invalidate: () => void) {
  if (typeof BroadcastChannel !== 'function') return
  const subscription = new BroadcastChannel(channelName)
  channel = subscription
  subscription.onmessage = (event: MessageEvent<unknown>) => {
    if (event.data === unreadChanged) invalidate()
  }
  return () => {
    subscription.close()
    if (channel === subscription) channel = undefined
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
