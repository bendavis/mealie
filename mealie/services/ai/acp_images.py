from base64 import b64encode
from collections.abc import Sequence
from dataclasses import dataclass
from io import BytesIO

from fastapi import HTTPException, UploadFile
from PIL import Image, ImageOps
from pillow_heif import register_heif_opener
from starlette.concurrency import run_in_threadpool

register_heif_opener()

MAX_IMAGES = 3
MAX_IMAGE_BYTES = 12 * 1024**2
MAX_IMAGE_PIXELS = 50_000_000
MAX_IMAGE_DIMENSION = 1536
IMAGE_FORMATS = ("JPEG", "PNG", "WEBP", "HEIF", "GIF")


@dataclass(frozen=True)
class ChatImage:
    name: str
    data: str


def _encode_image(data: bytes) -> str:
    try:
        with Image.open(BytesIO(data), formats=IMAGE_FORMATS) as image:
            if image.width * image.height > MAX_IMAGE_PIXELS:
                raise HTTPException(422, "The photo must be 50 megapixels or smaller.")
            normalized = ImageOps.exif_transpose(image)
            normalized.thumbnail((MAX_IMAGE_DIMENSION, MAX_IMAGE_DIMENSION), Image.Resampling.LANCZOS)
            rgba = normalized.convert("RGBA")
            rgb = Image.new("RGB", rgba.size, "white")
            rgb.paste(rgba, mask=rgba.getchannel("A"))
            jpeg = BytesIO()
            rgb.save(jpeg, "JPEG", quality=82)
    except Image.DecompressionBombError as exc:
        raise HTTPException(422, "The photo must be 50 megapixels or smaller.") from exc
    except (OSError, SyntaxError, ValueError) as exc:
        raise HTTPException(422, "Select a readable JPEG, PNG, WebP, HEIC, or GIF image.") from exc
    return b64encode(jpeg.getvalue()).decode("ascii")


async def prepare_chat_images(uploads: Sequence[UploadFile]) -> list[ChatImage]:
    if len(uploads) > MAX_IMAGES:
        raise HTTPException(422, f"Attach up to {MAX_IMAGES} photos per message.")
    images: list[ChatImage] = []
    for upload in uploads:
        size = upload.size
        if size is not None and size > MAX_IMAGE_BYTES:
            raise HTTPException(413, "Each photo must be 12 MB or smaller.")
        data = await upload.read(MAX_IMAGE_BYTES + 1)
        if len(data) > MAX_IMAGE_BYTES:
            raise HTTPException(413, "Each photo must be 12 MB or smaller.")
        name = (upload.filename or "").replace("\\", "/").rsplit("/", 1)[-1]
        name = "".join(char for char in name if char.isprintable()).strip()[:150] or "Photo"
        images.append(ChatImage(name, await run_in_threadpool(_encode_image, data)))
    return images
