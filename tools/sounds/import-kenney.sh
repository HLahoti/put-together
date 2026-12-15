#!/usr/bin/env bash
# Copies Kenney's CC0 sound packs into shared-assets/sounds with short, regular
# names, which the app's sound catalog is generated from (ui/build.gradle.kts).
#   tools/sounds/import-kenney.sh ~/Desktop/kenney_impact-sounds ~/Desktop/kenney_music-jingles
#
#   impactWood_light_003.ogg     -> impact/wood_light_3.ogg    (takes of one sound: played at random)
#   footstep_wood_001.ogg        -> footstep/wood_1.ogg
#   Steel jingles/jingles_STEEL07.ogg -> jingle/steel_07.ogg   (each one its own tune)
#
# Re-running replaces those three folders. Files are copied as they are (Ogg Vorbis).
set -euo pipefail
cd "$(dirname "$0")/../.."

impact="${1:?usage: $0 <kenney_impact-sounds dir> <kenney_music-jingles dir>}"
jingles="${2:?usage: $0 <kenney_impact-sounds dir> <kenney_music-jingles dir>}"
out=shared-assets/sounds

rm -rf "$out/impact" "$out/footstep" "$out/jingle"
mkdir -p "$out/impact" "$out/footstep" "$out/jingle"

for f in "$impact"/Audio/*.ogg; do
    name=$(basename "$f" .ogg)                 # impactWood_light_003, impactMining_002, footstep_wood_001
    take=$((10#${name##*_}))                   # 3
    stem=${name%_*}                            # impactWood_light, impactMining, footstep_wood
    case "$stem" in
        footstep_*) dir=footstep; stem=${stem#footstep_} ;;
        impact*)    dir=impact;   stem=${stem#impact} ;;
        *) echo "Skipping $f (unknown kind)" >&2; continue ;;
    esac
    # Wood_light -> wood_light, GlassHeavy -> glass_heavy (BSD sed has no \L, hence tr).
    stem=$(echo "$stem" | sed -E 's/([a-z])([A-Z])/\1_\2/g' | tr '[:upper:]' '[:lower:]')
    cp "$f" "$out/$dir/${stem}_${take}.ogg"
done

for d in "$jingles"/Audio/*/; do
    for f in "$d"*.ogg; do
        name=$(basename "$f" .ogg)             # jingles_STEEL07
        code=${name#jingles_}                  # STEEL07
        num=${code: -2}                        # 07
        set=$(echo "${code%??}" | tr '[:upper:]' '[:lower:]')   # steel
        case "$set" in
            nes) set=8bit ;;
            pizzi) set=pizzicato ;;
        esac
        cp "$f" "$out/jingle/${set}_${num}.ogg"
    done
done

cp "$impact/License.txt" "$out/LICENSE-kenney-impact-sounds.txt"
cp "$jingles/License.txt" "$out/LICENSE-kenney-music-jingles.txt"

echo "Imported $(find "$out" -name '*.ogg' | wc -l | tr -d ' ') sounds into $out:"
for k in impact footstep jingle; do echo "  $k: $(ls "$out/$k" | wc -l | tr -d ' ')"; done
