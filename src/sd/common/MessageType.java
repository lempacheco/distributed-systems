package sd.common;

public enum MessageType {

    // CLIENT -> SERVER
    REGISTO               (1,  false, true),
    LOGIN                 (2,  false, true),
    SUBMETER              (3,  false, false),
    ESTADO                (4,  false, false),
    ADD_AGENTE            (10, true,  false),
    REMOVER_AGENTE        (11, true,  false),
    NOVA_JANELA           (12, true,  false),
    ESTADO_SISTEMA        (13, true,  false),

    // SERVER -> CLIENT
    OK                    (20, false, false),
    ERRO                  (21, false, false),
    RESULTADO             (22, false, false),
    NOTIF_BLOQUEADA       (23, false, false),
    NOTIF_RETOMADA        (24, false, false),
    ESTADO_RESP           (25, false, false),
    ESTADO_SISTEMA_RESP   (26, false, false);

    public final int code;
    public final boolean adminOnly;
    public final boolean allowedBeforeLogin;

    MessageType(int code, boolean adminOnly, boolean allowedBeforeLogin) {
        this.code = code;
        this.adminOnly = adminOnly;
        this.allowedBeforeLogin = allowedBeforeLogin;
    }

    private static final MessageType[] BY_CODE = new MessageType[32];
    static {
        for (MessageType t : values()) BY_CODE[t.code] = t;
    }

    public static MessageType fromCode(int code) {
        return (code >= 0 && code < BY_CODE.length) ? BY_CODE[code] : null;
    }
}