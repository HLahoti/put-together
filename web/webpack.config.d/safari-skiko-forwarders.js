// Safari 27.2 workaround (WebKit bug 329421, JetBrains CMP-10986; the WebKit fix
// isn't in a shipped Safari yet).
//
// Skiko's JavaScript glue has one forwarder per Skia function:
//     name=(...e)=>(name=loadedWasm._.name)(...e)
// Once Safari's JavaScript engine optimises these, the call is a tail call into
// WebAssembly and number arguments can arrive in Skia as zero or NaN. Skia then
// refuses to make things ("Can't wrap nullptr", "Failed to Image::makeFromBitmap")
// and the page stays white. Keeping the call inside a try block stops the faulty
// optimisation:
//     name=(...e)=>{try{return(name=loadedWasm._.name)(...e)}finally{}}
//
// This rewrites every forwarder in the finished bundle, after minification, and
// fails the build if it finds none: a Skiko update that changes the glue must not
// silently drop the workaround. Remove it once Safari ships the fix.
// Thanks to github.com/MarcinMoskala/compose-safari-drag-repro and
// github.com/ber4444/compose-multiplatform-chess/pull/190 for tracking this down.

const webpack = require("webpack");

const FORWARDER =
    /([A-Za-z_$][\w$]*)\s*=\s*\(\.\.\.([A-Za-z_$][\w$]*)\)\s*=>\s*\(\s*\1\s*=\s*([A-Za-z_$][\w$]*\._(?:\.[A-Za-z_$][\w$]*|\["[^"]+"\]))\s*\)\s*\(\.\.\.\2\)/g;

class SafariSkikoForwarders {
    apply(compiler) {
        compiler.hooks.thisCompilation.tap("SafariSkikoForwarders", (compilation) => {
            compilation.hooks.processAssets.tap(
                // After Terser (OPTIMIZE_SIZE), so the minifier can't fold the try away.
                { name: "SafariSkikoForwarders", stage: webpack.Compilation.PROCESS_ASSETS_STAGE_OPTIMIZE_INLINE },
                (assets) => {
                    let total = 0;
                    for (const file of Object.keys(assets)) {
                        if (!file.endsWith(".js") && !file.endsWith(".mjs")) continue;
                        const source = assets[file].source().toString();
                        let count = 0;
                        const rewritten = source.replace(FORWARDER, (match, name, rest, target) => {
                            count++;
                            return `${name}=(...${rest})=>{try{return(${name}=${target})(...${rest})}finally{}}`;
                        });
                        if (count > 0) {
                            compilation.updateAsset(file, new webpack.sources.RawSource(rewritten));
                            total += count;
                        }
                    }
                    if (total === 0) {
                        compilation.errors.push(new webpack.WebpackError(
                            "SafariSkikoForwarders: no Skiko forwarders found, so the Safari 27.2 workaround " +
                            "would not apply. Check web/webpack.config.d/safari-skiko-forwarders.js against the new Skiko glue.",
                        ));
                    } else {
                        console.log(`SafariSkikoForwarders: kept ${total} Skiko forwarders out of tail position`);
                    }
                },
            );
        });
    }
}

config.plugins = config.plugins || [];
config.plugins.push(new SafariSkikoForwarders());
