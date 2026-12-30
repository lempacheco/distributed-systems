package sd.common;

import java.io.DataInputStream;
import java.io.IOException;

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
    ESTADO_SISTEMA_RESP   (26, false, false),
    AGENTE_ADICIONADO     (27, false, false);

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

    public Message deserialize(DataInputStream in) throws IOException {
        switch (this) {
            case REGISTO:
                return Registration.deserialize(in);
            case LOGIN:
                return Login.deserialize(in);
            case SUBMETER:
                return Submission.deserialize(in);
            case ADD_AGENTE:
                return NewAgent.deserialize(in);
            case REMOVER_AGENTE:
            case AGENTE_ADICIONADO:
                return AgentId.deserialize(in);
            case NOVA_JANELA:
                return NewWindow.deserialize(in);
            case ERRO:
            case NOTIF_BLOQUEADA:
                return Text.deserialize(in);
            case RESULTADO:
                return StringList.deserialize(in);
            case ESTADO_RESP:
                return ClientStatus.deserialize(in);
            case ESTADO_SISTEMA_RESP:
                return SystemStatus.deserialize(in);
            case ESTADO:
            case ESTADO_SISTEMA:
            case OK:
            case NOTIF_RETOMADA:
                return new Empty();
            default:
                throw new IOException("message type without format: " + this);
        }
    }
}