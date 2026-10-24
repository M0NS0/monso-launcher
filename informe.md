# Otros modelos frente a Gemma 4 E2B

Mitad de los casos del banco (conversación), en el procesador del servidor (4 hilos).

## gemma-4-E2B

Modelo: `modelo.litertlm` · CPU 4 hilos · decodificación restringida: sí · pensar: no
Carga del motor: 3.8 s
## Conversación: 29/31 turnos bien (94 %)
- Primera respuesta: mediana 22.9 s · máx. 24.0 s (en el CPU del servidor; en el móvil va por GPU)
- Turno completo con herramienta y respuesta: mediana 23.9 s
- Fichas tras el primer turno (instrucciones + herramientas + petición + respuesta): mediana 3554
| caso | petición | resultado | herramientas | respuesta |

## lfm2.5-1.2B

Modelo: `modelo.litertlm` · CPU 4 hilos · decodificación restringida: no · pensar: no
Carga del motor: 6.1 s

## lfm2.5-230M

Modelo: `modelo.litertlm` · CPU 4 hilos · decodificación restringida: no · pensar: no
Carga del motor: 0.3 s

## qwen3-0.6B

Modelo: `modelo.litertlm` · CPU 4 hilos · decodificación restringida: no · pensar: no
Carga del motor: 0.7 s
## Conversación: 0/1 turnos bien (0 %)
- Primera respuesta: mediana 86.2 s · máx. 86.2 s (en el CPU del servidor; en el móvil va por GPU)
- Turno completo con herramienta y respuesta: mediana 86.2 s
- Fichas tras el primer turno (instrucciones + herramientas + petición + respuesta): mediana 4091
| caso | petición | resultado | herramientas | respuesta |

