#!/bin/sh
set -eu

case "$1" in
    import-models)
        cd /files
        test -d blobs
        test -d manifests
        if [ -z "$(find manifests -type f -print -quit)" ]; then
            echo 'No model manifests found in the selected folder.' >&2
            exit 1
        fi
        if [ -n "$(find blobs manifests ! -type f ! -type d -print -quit)" ]; then
            echo 'Copy the actual model files into the source folder before importing.' >&2
            exit 1
        fi

        # Stage only missing files. Conflicting tags or blobs leave the existing store intact.
        stage=$(mktemp -d /data/.models-XXXXXX)
        trap 'rm -rf "$stage"' EXIT
        find blobs manifests -type f -exec sh -eu -c '
            stage=$1
            shift
            for file do
                existing="/data/models/$file"
                if [ -e "$existing" ]; then
                    if ! cmp -s "$file" "$existing"; then
                        echo "Model file differs from the installed copy: $file" >&2
                        exit 1
                    fi
                else
                    mkdir -p "$stage/${file%/*}"
                    cp "$file" "$stage/$file"
                fi
            done
        ' sh "$stage" {} +
        cd "$stage"

        # Publish manifests after all staged blobs are in their final locations.
        for directory in blobs manifests; do
            if [ -d "$directory" ]; then
                find "$directory" -type f -exec sh -eu -c '
                    for file do
                        mkdir -p "/data/models/${file%/*}"
                        mv "$file" "/data/models/$file"
                    done
                ' sh {} +
            fi
        done
        ;;
    archive)
        tar -cf "/files/$2" -C /data .
        ;;
    check-empty)
        if [ -n "$(ls -A /data)" ]; then
            echo "Destination volume $2 contains data. Use empty volumes for restore." >&2
            exit 1
        fi
        ;;
    restore)
        tar -xf "/files/$2" -C /data
        ;;
    *)
        echo "Unknown volume operation: $1" >&2
        exit 1
        ;;
esac
