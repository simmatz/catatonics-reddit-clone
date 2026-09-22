const MAX_IMAGE_SIZE_BYTES = 5 * 1024 * 1024;
const ALLOWED_IMAGE_TYPES = ['image/jpeg', 'image/png', 'image/gif'];

export function validateImageFile(file: File): string | null {
  if (!ALLOWED_IMAGE_TYPES.includes(file.type)) {
    return 'Only JPEG, PNG, or GIF images are supported.';
  }

  if (file.size > MAX_IMAGE_SIZE_BYTES) {
    return 'Image must be 5MB or smaller.';
  }

  return null;
}
