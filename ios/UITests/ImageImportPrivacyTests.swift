import XCTest
import ImageIO
import UIKit

/// `ImageImport.prepare` — the one path a photo takes into a repository — checked for what it
/// promises: no location leaves the phone, a portrait photo stays upright, a 48 MP photo neither
/// stays 48 MP nor takes the process down, and a transparent picture is not turned black.
///
/// Plain XCTest, not a UI test: `Shared/ImageImport.swift` is compiled into this bundle (see
/// `project.yml`), because it needs UIKit and so cannot live in YantraCore. Nothing is launched.
final class ImageImportPrivacyTests: XCTestCase {

    // MARK: building inputs

    /// A `width`×`height` picture whose left half is red and right half blue, as the sensor saw it.
    private func halves(_ width: Int, _ height: Int, alpha: Bool = false) -> CGImage {
        let space = CGColorSpace(name: CGColorSpace.sRGB)!
        let info = alpha ? CGImageAlphaInfo.premultipliedLast.rawValue : CGImageAlphaInfo.noneSkipLast.rawValue
        let ctx = CGContext(data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0,
                            space: space, bitmapInfo: info)!
        if alpha { ctx.clear(CGRect(x: 0, y: 0, width: width, height: height)); return ctx.makeImage()! }
        ctx.setFillColor(CGColor(red: 1, green: 0, blue: 0, alpha: 1))
        ctx.fill(CGRect(x: 0, y: 0, width: width / 2, height: height))
        ctx.setFillColor(CGColor(red: 0, green: 0, blue: 1, alpha: 1))
        ctx.fill(CGRect(x: width / 2, y: 0, width: width - width / 2, height: height))
        return ctx.makeImage()!
    }

    /// A JPEG carrying a camera's metadata: where it was taken, which way is up, what took it.
    private func cameraJPEG(_ image: CGImage, orientation: Int = 1) -> Data {
        let out = NSMutableData()
        let dest = CGImageDestinationCreateWithData(out as CFMutableData, "public.jpeg" as CFString, 1, nil)!
        let props: [CFString: Any] = [
            kCGImagePropertyOrientation: orientation,
            kCGImagePropertyGPSDictionary: [
                kCGImagePropertyGPSLatitude: 53.3438,
                kCGImagePropertyGPSLatitudeRef: "N",
                kCGImagePropertyGPSLongitude: 6.2546,
                kCGImagePropertyGPSLongitudeRef: "W",
            ] as [CFString: Any],
            kCGImagePropertyExifDictionary: [
                kCGImagePropertyExifDateTimeOriginal: "2026:12:29 09:30:00",
            ] as [CFString: Any],
            kCGImagePropertyTIFFDictionary: [
                kCGImagePropertyTIFFMake: "TestCam",
                kCGImagePropertyTIFFOrientation: orientation,
            ] as [CFString: Any],
        ]
        CGImageDestinationAddImage(dest, image, props as CFDictionary)
        XCTAssertTrue(CGImageDestinationFinalize(dest))
        return out as Data
    }

    private func png(_ image: CGImage) -> Data {
        let out = NSMutableData()
        let dest = CGImageDestinationCreateWithData(out as CFMutableData, "public.png" as CFString, 1, nil)!
        CGImageDestinationAddImage(dest, image, nil)
        XCTAssertTrue(CGImageDestinationFinalize(dest))
        return out as Data
    }

    // MARK: reading outputs

    private func properties(_ data: Data) -> [CFString: Any] {
        let source = CGImageSourceCreateWithData(data as CFData, nil)!
        return (CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any]) ?? [:]
    }

    private func decode(_ data: Data) -> CGImage {
        let source = CGImageSourceCreateWithData(data as CFData, nil)!
        return CGImageSourceCreateImageAtIndex(source, 0, nil)!
    }

    /// The colour at (x, y), y counted from the top, as 0–255 RGB.
    private func pixel(_ image: CGImage, _ x: Int, _ y: Int) -> (r: Int, g: Int, b: Int) {
        let space = CGColorSpace(name: CGColorSpace.sRGB)!
        var bytes = [UInt8](repeating: 0, count: image.width * image.height * 4)
        let ctx = CGContext(data: &bytes, width: image.width, height: image.height, bitsPerComponent: 8,
                            bytesPerRow: image.width * 4, space: space,
                            bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
        ctx.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
        let i = (y * image.width + x) * 4
        return (Int(bytes[i]), Int(bytes[i + 1]), Int(bytes[i + 2]))
    }

    // MARK: the promises

    func testTheLocationAndTheCameraDetailsAreGone() throws {
        let input = cameraJPEG(halves(400, 300))
        XCTAssertNotNil(properties(input)[kCGImagePropertyGPSDictionary], "the input should carry GPS to begin with")

        let out = try XCTUnwrap(ImageImport.prepare(input))
        let props = properties(out)
        XCTAssertNil(props[kCGImagePropertyGPSDictionary], "GPS survived the import")
        let exif = props[kCGImagePropertyExifDictionary] as? [CFString: Any] ?? [:]
        XCTAssertNil(exif[kCGImagePropertyExifDateTimeOriginal], "the capture time survived")
        let tiff = props[kCGImagePropertyTIFFDictionary] as? [CFString: Any] ?? [:]
        XCTAssertNil(tiff[kCGImagePropertyTIFFMake], "the camera's make survived")
    }

    /// Orientation 6 is how a phone held upright writes a photo: the pixels lie on their side and a
    /// flag says "turn me 90° clockwise". The flag goes, so the turn must already be in the pixels.
    func testAPortraitPhotoComesOutUpright() throws {
        // Sensor pixels: 400 wide, red on the left. Shown upright: 300 wide, 400 tall, red on top.
        let input = cameraJPEG(halves(400, 300), orientation: 6)
        let out = try XCTUnwrap(ImageImport.prepare(input))
        let props = properties(out)
        let orientation = (props[kCGImagePropertyOrientation] as? NSNumber)?.intValue ?? 1
        XCTAssertEqual(orientation, 1, "the output still asks to be turned")

        let image = decode(out)
        XCTAssertEqual(image.width, 300)
        XCTAssertEqual(image.height, 400)
        let top = pixel(image, 150, 50), bottom = pixel(image, 150, 350)
        XCTAssertTrue(top.r > 180 && top.b < 80, "the top should be the sensor's left (red), was \(top)")
        XCTAssertTrue(bottom.b > 180 && bottom.r < 80, "the bottom should be the sensor's right (blue), was \(bottom)")
    }

    /// 8000×6000 is a 48 MP photo. It must come out at 2048 on the long edge, keep its shape, and
    /// not take the test process down on the way.
    func testALargePhotoIsBroughtDownToTheLongEdge() throws {
        let input = cameraJPEG(halves(8000, 6000))
        let out = try XCTUnwrap(ImageImport.prepare(input))
        let image = decode(out)
        XCTAssertEqual(max(image.width, image.height), ImageImport.maxEdge)
        XCTAssertEqual(image.width, 2048)
        XCTAssertEqual(image.height, 1536)
        XCTAssertLessThan(out.count, input.count, "the copy for the repository is larger than the photo")
    }

    func testASmallPictureIsNotScaledUp() throws {
        let out = try XCTUnwrap(ImageImport.prepare(cameraJPEG(halves(300, 200))))
        let image = decode(out)
        XCTAssertEqual(image.width, 300)
        XCTAssertEqual(image.height, 200)
    }

    /// A JPEG has no transparency; a transparent PNG must land on white, not on black.
    func testATransparentPictureLandsOnWhite() throws {
        let out = try XCTUnwrap(ImageImport.prepare(png(halves(64, 64, alpha: true))))
        let p = pixel(decode(out), 32, 32)
        XCTAssertTrue(p.r > 240 && p.g > 240 && p.b > 240, "transparent pixels came out as \(p), not white")
    }

    func testDataThatIsNotAPictureIsRefused() {
        XCTAssertNil(ImageImport.prepare(Data("not a picture".utf8)))
        XCTAssertNil(ImageImport.prepare(Data()))
    }
}
