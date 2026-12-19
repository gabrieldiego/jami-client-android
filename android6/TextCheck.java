import net.jami.model.interaction.TextMessage;

// Local model smoke test. No account, native daemon, SMS or messages sent.
public final class TextCheck {
    public static void main(String[] args) {
        String text = "hello 👋🏽\nمرحباً • café • 你好";
        TextMessage sent = new TextMessage(null, "test", "1f", null, text);
        TextMessage received = new TextMessage("peer", "test", 42L, null, text, true, "parent");
        TextMessage copy = new TextMessage(received);
        if (sent.isIncoming() || sent.getDaemonId() != 31L || !text.equals(sent.getBody()))
            throw new AssertionError("Outgoing message");
        if (!received.isIncoming() || !"parent".equals(received.getReplyToId()))
            throw new AssertionError("Reply metadata");
        if (!copy.isIncoming() || copy.getTimestamp() != 42L || !text.equals(copy.getBody()))
            throw new AssertionError("Inbound message copy");
        System.out.println("PASS: outgoing, incoming, reply ID, multilingual text and emoji");
    }
}
