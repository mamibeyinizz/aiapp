// F8: fiş bildirimleri — sahte messaging, Firestore EMÜLATÖRÜ.
import { test, beforeEach, before } from "node:test";
import assert from "node:assert/strict";
import { getFirestore } from "firebase-admin/firestore";
import { onTicketCreatedCore, onTicketUpdatedCore, ticketSummary, type PushMessage, type PushMessenger } from "../src/ticketPush";
import { initEmulatorApp, clearEmulators } from "./helpers";

before(initEmulatorApp);
const db = () => getFirestore();

class FakeMessenger implements PushMessenger {
  sent: PushMessage[] = [];
  fail = new Map<string, string>();
  async sendEach(messages: PushMessage[]) {
    this.sent.push(...messages);
    return { responses: messages.map((m) => this.fail.has(m.token) ? { success: false, error: { code: this.fail.get(m.token) } } : { success: true }) };
  }
}

beforeEach(async () => {
  await clearEmulators();
  const u = db().collection("users");
  await u.doc("k1").set({ rol: "mutfak", branchId: "b1", fcmToken: "tok-k1" });
  await u.doc("k2").set({ rol: "mutfak", branchId: "b1", fcmToken: "tok-k2", aktif: false });   // pasif
  await u.doc("k3").set({ rol: "mutfak", branchId: "b1", fcmToken: "" });                       // tokensız
  await u.doc("k4").set({ rol: "mutfak", branchId: "b2", fcmToken: "tok-k4" });                 // başka şube
  await u.doc("bar1").set({ rol: "bar", branchId: "b1", fcmToken: "tok-bar1" });
  await u.doc("m1").set({ rol: "mudur", branchId: "b1", fcmToken: "tok-m1" });
  await u.doc("g1").set({ rol: "garson", branchId: "b1", fcmToken: "tok-g1" });
  await u.doc("g2").set({ rol: "garson", branchId: "b2", fcmToken: "tok-g2" });
  await u.doc("komi1").set({ rol: "komi", branchId: "b1", fcmToken: "tok-komi1" });
  await u.doc("komi2").set({ rol: "komi", branchId: "b2", fcmToken: "tok-komi2" });
});

const ticket = (o: Record<string, unknown> = {}) => ({
  branchId: "b1", istasyon: "mutfak", masaAd: "Bahçe 6", durum: "yeni", olusturanUid: "g1",
  kalemler: [{ ad: "Lahmacun", adet: 2, porsiyonAd: "Duble", not: "acısız", fiyatKurus: 100 }], musteriNotu: "Ahmet bey", ...o,
});

test("ticketSummary: en çok 3 kalem + kalan sayısı; not yok; 100 karakter sınırı", () => {
  assert.equal(ticketSummary([{ ad: "A", adet: 2, porsiyonAd: "Duble", not: "x" }, { ad: "B", adet: 1 }]), "2× A (Duble), 1× B");
  assert.equal(ticketSummary([1, 2, 3, 4, 5].map((i) => ({ ad: `U${i}`, adet: 1 }))), "1× U1, 1× U2, 1× U3 +2");
  assert.ok(ticketSummary([{ ad: "x".repeat(200), adet: 1 }]).length <= 100);
  assert.equal(ticketSummary(undefined), "");
});

test("yeni fiş: yalnızca şubenin o istasyon rolündeki aktif, tokenlı kullanıcıları; müdüre/bara/başka şubeye yok; data biçimi", async () => {
  const m = new FakeMessenger();
  const r = await onTicketCreatedCore(db(), m, "o1_mutfak", ticket());
  assert.deepEqual(m.sent.map((x) => x.token), ["tok-k1"]);
  assert.equal(r.gonderilen, 1);
  const msg = m.sent[0];
  assert.equal(msg.android.priority, "high");
  assert.equal(msg.android.ttl, 600000);
  assert.equal((msg as unknown as Record<string, unknown>).notification, undefined, "notification bloğu yok");
  assert.deepEqual(msg.data, { type: "ticket_new", ticketId: "o1_mutfak", branchId: "b1", masaAd: "Bahçe 6", istasyon: "mutfak", ozet: "2× Lahmacun (Duble)", hedef: "rol:mutfak" });
  for (const v of Object.values(msg.data)) assert.equal(typeof v, "string");
  assert.ok(!JSON.stringify(msg).includes("acısız") && !JSON.stringify(msg).includes("Ahmet"), "not/müşteri notu yok");

  const bm = new FakeMessenger();
  await onTicketCreatedCore(db(), bm, "o1_bar", ticket({ istasyon: "bar" }));
  assert.deepEqual(bm.sent.map((x) => x.token), ["tok-bar1"]);
});

test("yeni fiş: durum yeni değilse / istasyon bilinmiyorsa / şube yoksa gönderim yok", async () => {
  const m = new FakeMessenger();
  await onTicketCreatedCore(db(), m, "t", ticket({ durum: "hazir" }));
  await onTicketCreatedCore(db(), m, "t", ticket({ istasyon: "komi" }));
  await onTicketCreatedCore(db(), m, "t", ticket({ branchId: "" }));
  await onTicketCreatedCore(db(), m, "t", undefined);
  assert.equal(m.sent.length, 0);
});

test("hazır: oluşturan garson + şubenin komileri; hedef alanları", async () => {
  const m = new FakeMessenger();
  await onTicketUpdatedCore(db(), m, "o1_mutfak", ticket({ durum: "hazirlaniyor" }), ticket({ durum: "hazir" }));
  assert.deepEqual(m.sent.map((x) => [x.token, x.data.hedef, x.data.type]),
    [["tok-g1", "uid:g1", "ticket_ready"], ["tok-komi1", "rol:komi", "ticket_ready"]]);
  const m2 = new FakeMessenger();
  await onTicketUpdatedCore(db(), m2, "o1_bar", ticket({ durum: "yeni", istasyon: "bar" }), ticket({ durum: "hazir", istasyon: "bar" }));
  assert.equal(m2.sent.length, 2, "yeni→hazir (bar) da bildirir");
});

test("hazır: WP numaralı olusturanUid'e gönderim yok (yalnız komiler); başka şubedeki garsona yok; mutfak rolündeki oluşturana yok", async () => {
  for (const uid of ["1042", "g2", "k1", "yok/olan"]) {
    const m = new FakeMessenger();
    await onTicketUpdatedCore(db(), m, "t", ticket({ durum: "hazirlaniyor", olusturanUid: uid }), ticket({ durum: "hazir", olusturanUid: uid }));
    assert.deepEqual(m.sent.map((x) => x.token), ["tok-komi1"], uid);
  }
});

test("hazır: teslim→hazir (teslimi geri alma), hazir→hazir, hazir→teslim bildirim üretmez", async () => {
  const m = new FakeMessenger();
  await onTicketUpdatedCore(db(), m, "t", ticket({ durum: "teslim" }), ticket({ durum: "hazir" }));
  await onTicketUpdatedCore(db(), m, "t", ticket({ durum: "hazir" }), ticket({ durum: "hazir", x: 1 }));
  await onTicketUpdatedCore(db(), m, "t", ticket({ durum: "hazir" }), ticket({ durum: "teslim" }));
  assert.equal(m.sent.length, 0);
});

test("aynı token iki kullanıcıda (ortak tablet) → tek mesaj; geçersiz token temizlenir, diğer hatalarda temizlenmez", async () => {
  await db().collection("users").doc("komi1").update({ fcmToken: "tok-g1" });   // garson ve komi aynı tablette
  await db().collection("users").doc("komi3").set({ rol: "komi", branchId: "b1", fcmToken: "tok-komi3" });
  const m = new FakeMessenger();
  m.fail.set("tok-g1", "messaging/registration-token-not-registered");
  m.fail.set("tok-komi3", "messaging/internal-error");
  const r = await onTicketUpdatedCore(db(), m, "t", ticket({ durum: "hazirlaniyor" }), ticket({ durum: "hazir" }));
  assert.equal(m.sent.filter((x) => x.token === "tok-g1").length, 1);
  assert.equal(r.basarisiz, 2);
  assert.equal(r.temizlenen, 2, "token'ı tutan iki kullanıcı da temizlenir");
  assert.equal((await db().collection("users").doc("g1").get()).data()!.fcmToken, "");
  assert.equal((await db().collection("users").doc("komi1").get()).data()!.fcmToken, "");
  assert.equal((await db().collection("users").doc("komi3").get()).data()!.fcmToken, "tok-komi3");
});

test("geçersiz token: kullanıcı bu arada yeni token aldıysa silinmez", async () => {
  const m: PushMessenger = {
    async sendEach(messages) {
      await db().collection("users").doc("k1").update({ fcmToken: "tok-k1-yeni" });  // gönderim sırasında yenilendi
      return { responses: messages.map(() => ({ success: false, error: { code: "messaging/invalid-registration-token" } })) };
    },
  };
  const r = await onTicketCreatedCore(db(), m, "t", ticket());
  assert.equal(r.temizlenen, 0);
  assert.equal((await db().collection("users").doc("k1").get()).data()!.fcmToken, "tok-k1-yeni");
});

test("messaging hatası fırlatırsa yutulur (fiş akışı bozulmaz)", async () => {
  const m: PushMessenger = { async sendEach() { throw new Error("ağ"); } };
  const r = await onTicketCreatedCore(db(), m, "t", ticket());
  assert.equal(r.gonderilen, 0);
});
