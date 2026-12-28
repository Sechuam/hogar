package com.hogar.shared.web;

import jakarta.servlet.http.HttpServletRequest;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * IP del cliente para el rate limiting (D-075). Detrás de un proxy {@code getRemoteAddr} es la del proxy, y
 * todos los usuarios compartirían el mismo cupo.
 *
 * <p>Las IPv6 se reducen a su red /64, que es lo que recibe cada abonado: con la dirección completa,
 * bastaría cambiar de dirección dentro de la propia red para no agotar nunca el cupo.
 */
@Component
@EnableConfigurationProperties(ClientIpProperties.class)
public class ClientIp {

    /** Solo literales: {@link InetAddress#getByName} resolvería por DNS cualquier otro texto. */
    private static final Pattern IP_LITERAL = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}|[0-9a-fA-F:.]*:[0-9a-fA-F:.]*");
    private static final int IPV6_NETWORK_BYTES = 8;

    private final ClientIpProperties props;

    public ClientIp(ClientIpProperties props) {
        this.props = props;
    }

    public String of(HttpServletRequest request) {
        if (props.enabled()) {
            String value = request.getHeader(props.header());
            if (value != null) {
                // En cabeceras tipo X-Forwarded-For el cliente es el primero de la lista.
                String normalized = normalize(value.split(",", 2)[0].strip());
                if (normalized != null) {
                    return normalized;
                }
            }
        }
        String normalized = normalize(request.getRemoteAddr());
        return normalized != null ? normalized : String.valueOf(request.getRemoteAddr());
    }

    /** Forma canónica de la IP (red /64 si es IPv6), o {@code null} si no es una IP. */
    static String normalize(String ip) {
        if (ip == null || !IP_LITERAL.matcher(ip).matches()) {
            return null;
        }
        try {
            InetAddress address = InetAddress.getByName(ip);
            if (address instanceof Inet6Address) {
                byte[] network = Arrays.copyOf(Arrays.copyOf(address.getAddress(), IPV6_NETWORK_BYTES), 16);
                return InetAddress.getByAddress(network).getHostAddress() + "/64";
            }
            return address.getHostAddress();
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
