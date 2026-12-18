"use client";

import { Client, type IMessage } from "@stomp/stompjs";
import { ensureAccessToken, getAccessToken, tryRefresh } from "@/lib/api/client";

const WS = process.env.NEXT_PUBLIC_WS_URL ?? "ws://localhost:8080/ws";

export type Handlers = {
  onEvent?: (payload: unknown) => void;
  onMessage?: (payload: unknown) => void;
  onAck?: (payload: unknown) => void;
};

let client: Client | null = null;
const listeners = new Set<Handlers>();
let stopped = false;

function ensureClient() {
  if (client?.active) return;
  client = new Client({
    brokerURL: WS,
    reconnectDelay: 3000,
    beforeConnect: async () => {
      if (!getAccessToken()) {
        await ensureAccessToken();
      }
      client!.connectHeaders = { Authorization: `Bearer ${getAccessToken() ?? ""}` };
    },
    onConnect: () => {
      client!.subscribe("/user/queue/events", (m: IMessage) => {
        const data = JSON.parse(m.body);
        listeners.forEach((h) => h.onEvent?.(data));
      });
      client!.subscribe("/user/queue/messages", (m: IMessage) => {
        const data = JSON.parse(m.body);
        listeners.forEach((h) => h.onMessage?.(data));
      });
      client!.subscribe("/user/queue/ack", (m: IMessage) => {
        const data = JSON.parse(m.body);
        listeners.forEach((h) => h.onAck?.(data));
      });
    },
    onStompError: () => {
      if (!stopped) void tryRefresh();
    },
    onWebSocketClose: () => {
      if (stopped) return;
      void tryRefresh();
    },
  });
  client.activate();
}

export function subscribeWs(h: Handlers): () => void {
  listeners.add(h);
  stopped = false;
  ensureClient();
  return () => {
    listeners.delete(h);
  };
}

export function disconnectWs() {
  stopped = true;
  listeners.clear();
  void client?.deactivate();
  client = null;
}

export function sendChat(conversationId: string, content: string) {
  client?.publish({
    destination: "/app/chat.send",
    body: JSON.stringify({ conversationId, clientMsgId: crypto.randomUUID(), content }),
  });
}
