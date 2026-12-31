import { describe, expect, it } from "vitest";
import { harness } from "./helpers";

describe("the testers' group", () => {
  it("is named by an administrator only", async () => {
    const h = harness();
    await h.sayIn(-100, 5, "/testers_group");
    await h.say(900, "/grant 5 premium");
    expect(h.count("createChatInviteLink")).toBe(0);
    await h.sayIn(-100, 900, "/testers_group");
    await h.say(5, "/testers");
    expect(h.last("createChatInviteLink")).toMatchObject({ chat_id: -100, creates_join_request: true });
  });

  it("lets Premium in, turns the rest down, and takes out who lost it", async () => {
    const h = harness();
    await h.sayIn(-100, 900, "/testers_group");
    await h.paid(5, "t1:premium:0:5", 700, "ch1");
    expect(h.count("createChatInviteLink")).toBe(1);
    await h.paid(6, "t1:vip:0:6", 300, "ch2");
    await h.asks(-100, 6);
    expect(h.count("approveChatJoinRequest")).toBe(0);
    expect(h.count("declineChatJoinRequest")).toBe(1);
    await h.asks(-100, 5);
    expect(h.last("approveChatJoinRequest")).toMatchObject({ user_id: 5 });
    await h.say(900, "/revoke 6");
    expect(h.count("banChatMember")).toBe(0);
    await h.say(900, "/refund ch1");
    expect(h.last("banChatMember")).toMatchObject({ chat_id: -100, user_id: 5 });
    expect(h.count("unbanChatMember")).toBe(1);
  });
});
