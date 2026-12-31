# Чужие работы внутри KitsuTube

| Что | Где используется | Лицензия |
|---|---|---|
| [Morphe patches](https://github.com/MorpheApp/morphe-patches) и [Morphe CLI](https://github.com/MorpheApp/morphe-cli) | основа APK | GPL-3.0 с условиями их NOTICE |
| [SponsorBlock](https://sponsor.ajay.app) | база рекламных вставок, запрашивается при включённой настройке | CC BY-NC-SA 4.0 |
| [MicroG-RE](https://github.com/MorpheApp/MicroG-RE) 7.6.1 | вложен в APK без изменений, ставится из мода | Apache-2.0 |
| [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) | получение потоков для скачивания | GPL-3.0-or-later |
| [Liquid Glass JS](https://github.com/dashersw/liquid-glass-js), © 2025 Armagan Amcalar | оптика стекла, перенесена в AGSL (`Glass.java`) | MIT |
| [Material Symbols](https://github.com/google/material-design-icons), Google | значки (`Glyph.java`) | Apache-2.0 |
| [ARSCLib](https://github.com/REAndroid/ARSCLib) | правка манифеста и ресурсов при сборке | Apache-2.0 |
| [JZlib](http://www.jcraft.com/jzlib/) | сжатие при сборке и применении патча | BSD |
| [ByeDPI](https://github.com/hufrea/byedpi) v0.17.3, © hufrea | обход DPI («ByeDPI»): отдельная программа `libbyedpi.so`, с одной правкой (не пропускать QUIC) | MIT |
| [hev-socks5-tunnel](https://github.com/heiher/hev-socks5-tunnel) 2.21.0, © hev, с hev-socks5-core, hev-task-system, yaml | туннель VpnService → SOCKS5 (`libhev-socks5-tunnel.so`) | MIT |
| [lwIP](https://github.com/heiher/lwip), © Swedish Institute of Computer Science | сетевой стек внутри туннеля | BSD-3-Clause |
| [tinyasr](https://github.com/dkaraush/tinyasr) | голосовой ввод: библиотека (`libkitsuasr.so`) и модели en-ru-uk и kk-ky. Модели обучены в основном на [YODAS v3](https://huggingface.co/datasets/espnet/yodas3) (CC BY 3.0) | Apache-2.0 |
| [Silero VAD](https://github.com/snakers4/silero-vad) | отличает речь от тишины при голосовом вводе | MIT |
| [Noto Color Emoji](https://github.com/googlefonts/noto-emoji) 2.047 и [Noto Emoji](https://github.com/google/fonts/tree/main/ofl/notoemoji), Google | шрифты эмодзи на выбор, без изменений | SIL OFL 1.1 |
| [Twemoji Mozilla](https://github.com/mozilla/twemoji-colr) 0.7.0; рисунки [Twemoji](https://github.com/twitter/twemoji), © Twitter, Inc и участники | шрифт эмодзи на выбор, без изменений | рисунки CC BY 4.0, сборка Apache-2.0 |
| jsoup, Rhino, nanojson, protobuf-javalite | зависимости NewPipeExtractor | MIT, MPL-2.0, Apache-2.0, BSD |

KitsuTube не связан с Google и YouTube.

## Liquid Glass JS (MIT)

Copyright (c) 2025 Armagan Amcalar

Permission is hereby granted, free of charge, to any person obtaining a copy of
this software and associated documentation files (the "Software"), to deal in
the Software without restriction, including without limitation the rights to
use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of
the Software, and to permit persons to whom the Software is furnished to do so,
subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## ByeDPI, hev-socks5-tunnel и его части (MIT)

Copyright (c) 2024 hufrea (ByeDPI)
Copyright (c) 2022 hev (hev-socks5-tunnel, hev-socks5-core, hev-task-system)
Copyright (c) 2022 hev (сборка yaml; сама libyaml — Copyright (c) 2017-2020 Ingy döt Net, 2006-2016 Kirill Simonov, MIT)

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## lwIP (BSD-3-Clause)

Copyright (c) 2001, 2002 Swedish Institute of Computer Science.
All rights reserved.

Redistribution and use in source and binary forms, with or without modification,
are permitted provided that the following conditions are met:

1. Redistributions of source code must retain the above copyright notice,
   this list of conditions and the following disclaimer.
2. Redistributions in binary form must reproduce the above copyright notice,
   this list of conditions and the following disclaimer in the documentation
   and/or other materials provided with the distribution.
3. The name of the author may not be used to endorse or promote products
   derived from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE AUTHOR ``AS IS'' AND ANY EXPRESS OR IMPLIED
WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF
MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT
SHALL THE AUTHOR BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT
OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING
IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY
OF SUCH DAMAGE.
