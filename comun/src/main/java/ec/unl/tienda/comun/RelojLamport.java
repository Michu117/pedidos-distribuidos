package ec.unl.tienda.comun;

/** Reloj logico del proceso. La version real la escribe E1 en {@code reloj/}. */
public interface RelojLamport {

    /** Suma 1 y devuelve el valor. */
    long evento();

    /** Guarda max(local, remoto) + 1 y devuelve el valor. */
    long alRecibir(long remoto);

    /** Guarda max(local, remoto) sin sumar. Solo para LATIDO. */
    void igualar(long remoto);

    long actual();
}
