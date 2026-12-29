import ImageIO
import UIKit

/// Turning a picked or shared photo into something a git repository can carry —
/// `data/image/ImageImport.kt`. One helper for the app and the share sheet, so both write the same
/// bytes.
///
/// A phone photo is several megabytes, git keeps every version of a binary forever, and the repo is
/// cloned to every device — so what goes in is a downscaled copy, and the original stays where it
/// was.
///
/// **Re-encoding is also how the location is removed**, which is the part that matters most and
/// shows least. A photo carries GPS coordinates in its EXIF, and committing one to a shared
/// workspace publishes where you were, to everyone with access, permanently — git does not forget.
/// A thumbnail made by ImageIO and compressed again carries no metadata at all.
///
/// Which creates the trap this exists to avoid: **orientation is EXIF too.** A phone almost never
/// rotates the pixels it captures; it writes them as the sensor saw them and records a flag saying
/// which way is up. `kCGImageSourceCreateThumbnailWithTransform` applies that flag to the pixels, so
/// the flag can go with the rest.
///
/// **Never decoded at full size.** Android samples down as it decodes (`inSampleSize`); ImageIO's
/// thumbnail does the same. A 48 MP photo decoded whole is about 190 MB, which a share extension's
/// memory limit does not allow, and `UIGraphicsImageRenderer` at the screen's scale wrote three
/// times the asked-for pixels on a 3x phone.
enum ImageImport {

    /// Long edge, in pixels. Comfortably beyond what any phone screen can show.
    static let maxEdge = 2048

    /// High enough that the difference is invisible on a photograph, low enough to matter in a repo.
    static let quality: CGFloat = 0.85

    /// The bytes to write, or nil for data that is not an image this device can decode.
    static func prepare(_ data: Data) -> Data? {
        guard let source = CGImageSourceCreateWithData(data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary),
              CGImageSourceGetCount(source) > 0 else { return nil }
        // Smaller than the cap is left at its size: the thumbnail is never scaled up.
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxEdge,
            kCGImageSourceShouldCacheImmediately: true,
        ]
        guard let image = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary),
              image.width > 0, image.height > 0 else { return nil }
        return UIImage(cgImage: image).jpegData(compressionQuality: quality)
    }
}
