import json, re, urllib.request
def get(u):
    return urllib.request.urlopen(u, timeout=60).read().decode()
def latest(base, g, a):
    x = get(f"{base}/{g.replace('.', '/')}/{a}/maven-metadata.xml")
    v = [s for s in re.findall(r"<version>([^<]+)</version>", x) if re.fullmatch(r"\d+(\.\d+)*", s)]
    return max(v, key=lambda s: [int(p) for p in s.split(".")])
G, C = "https://dl.google.com/dl/android/maven2", "https://repo1.maven.org/maven2"
for base, c in [(G,"com.android.tools.build:gradle"),(C,"org.jetbrains.kotlin:kotlin-gradle-plugin"),(G,"androidx.core:core-ktx"),(G,"androidx.appcompat:appcompat"),(G,"androidx.recyclerview:recyclerview"),(G,"androidx.lifecycle:lifecycle-viewmodel-ktx"),(G,"androidx.navigation:navigation-fragment-ktx"),(G,"androidx.constraintlayout:constraintlayout"),(G,"androidx.constraintlayout:constraintlayout-compose"),(G,"androidx.activity:activity-compose"),(G,"androidx.compose:compose-bom") if False else (G,"androidx.compose.material:material"),(C,"com.google.code.gson:gson"),(G,"androidx.test:runner"),(G,"androidx.test:rules"),(G,"androidx.test:core-ktx"),(G,"androidx.test.espresso:espresso-core")]:
    g, a = c.split(":")
    print("VER", c, latest(base, g, a))
cur = json.loads(get("https://services.gradle.org/versions/current"))
print("VER gradle", cur["version"], get(cur["checksumUrl"]).strip())
