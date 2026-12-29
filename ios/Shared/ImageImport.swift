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
        return UIImage(cgImage: flattened(image)).jpegData(compressionQuality: quality)
    }

    /// The picture on white, when it has transparency to lose.
    ///
    /// A JPEG has no alpha. Handed one with transparent pixels, the encoder keeps their colour,
    /// which is black — so a PNG logo or a sticker arrived as a black square with a shape in it.
    /// White is what the page it sits on looks like. An opaque photo is passed through untouched.
    static func flattened(_ image: CGImage) -> CGImage {
        switch image.alphaInfo {
        case .none, .noneSkipFirst, .noneSkipLast: return image
        default: break
        }
        let w = max(1, image.width), h = max(1, image.height)
        guard let space = CGColorSpace(name: CGColorSpace.sRGB),
              let ctx = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: 0,
                                  space: space, bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)
        else { return image }
        ctx.setFillColor(CGColor(red: 1, green: 1, blue: 1, alpha: 1))
        ctx.fill(CGRect(x: 0, y: 0, width: w, height: h))
        ctx.draw(image, in: CGRect(x: 0, y: 0, width: w, height: h))
        return ctx.makeImage() ?? image
    }
}
