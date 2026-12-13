| Program | Threads | Baseline time | Basic VC: slowdown | DJIT+: slowdown | FastTrack: slowdown | Baseline memory | Basic VC: memory | DJIT+: memory | FastTrack: memory | FastTrack vs DJIT+ memory |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Stress | 2 | 0.19 s | 3.66× | 3.31× | 2.93× | 1.1 MB | 5.0 MB | 5.0 MB | 3.0 MB | -39% |
| Stress | 4 | 0.21 s | 4.46× | 3.80× | 3.70× | 1.3 MB | 9.4 MB | 9.4 MB | 5.0 MB | -47% |
| Stress | 8 | 0.24 s | 6.37× | 5.03× | 4.74× | 1.7 MB | 19.8 MB | 19.8 MB | 9.0 MB | -55% |
| Stress | 16 | 0.26 s | 15.00× | 8.19× | 7.58× | 2.6 MB | 49.0 MB | 48.5 MB | 20.1 MB | -58% |
| Bank | 2 | 0.22 s | 3.51× | 3.34× | 3.28× | 0.9 MB | 1.8 MB | 1.8 MB | 1.5 MB | -19% |
| Bank | 4 | 0.25 s | 3.65× | 3.66× | 3.48× | 0.9 MB | 2.0 MB | 2.0 MB | 1.6 MB | -19% |
| Bank | 8 | 0.28 s | 4.03× | 4.01× | 3.77× | 0.9 MB | 2.2 MB | 2.1 MB | 1.6 MB | -24% |
| Bank | 16 | 0.31 s | 5.51× | 6.20× | 5.54× | 0.9 MB | 2.5 MB | 2.5 MB | 1.7 MB | -32% |
| ReadMostly | 2 | 0.21 s | 2.45× | 1.76× | 1.81× | 0.9 MB | 1.3 MB | 1.3 MB | 1.3 MB | -6% |
| ReadMostly | 4 | 0.22 s | 3.59× | 1.89× | 1.95× | 0.9 MB | 1.4 MB | 1.4 MB | 1.3 MB | -7% |
| ReadMostly | 8 | 0.25 s | 5.58× | 1.70× | 1.93× | 0.9 MB | 1.4 MB | 1.4 MB | 1.3 MB | -5% |
| ReadMostly | 16 | 0.27 s | 9.40× | 1.75× | 2.08× | 0.9 MB | 1.5 MB | 1.4 MB | 1.3 MB | -9% |
| Pipeline | 2 | 0.26 s | 2.16× | 2.18× | 2.02× | 0.9 MB | 29.3 MB | 29.3 MB | 13.3 MB | -55% |
| Pipeline | 4 | 0.24 s | 3.50× | 3.61× | 3.21× | 0.9 MB | 61.8 MB | 61.6 MB | 25.5 MB | -59% |
| Pipeline | 8 | 0.30 s | 4.78× | 4.58× | 4.01× | 0.9 MB | 141.5 MB | 141.9 MB | 60.5 MB | -57% |
| Pipeline | 16 | 0.45 s | 5.46× | 5.46× | 4.64× | 0.9 MB | 319.5 MB | 333.5 MB | 106.5 MB | -68% |

Median of 5 runs after 1 discarded warm-up run(s); JVM flags: -Xmx2g. Time is the child JVM's wall time; memory is its peak heap occupancy measured right after GC.
